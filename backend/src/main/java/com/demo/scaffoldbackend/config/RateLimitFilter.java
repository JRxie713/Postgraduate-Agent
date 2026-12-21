package com.demo.scaffoldbackend.config;

import com.demo.scaffoldbackend.common.result.Result;
import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 全局限流 + IP 黑名单 + UA 校验（反爬虫）
 *
 * <p>限流算法采用滑动窗口（Redis ZSET）：以当前时刻为右端点统计最近 60 秒的请求数，
 * 避免固定窗口在窗口切换瞬间出现"两倍阈值"的突刺。</p>
 */
public class RateLimitFilter extends OncePerRequestFilter {

    /** 滑动窗口长度：60 秒 */
    private static final long WINDOW_MS = 60_000L;

    /** ZSET 成员序号，保证同一毫秒内的多次请求也能各自占一个成员 */
    private static final AtomicLong SEQ = new AtomicLong();

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final boolean enabled;
    private final long globalPerMinute;
    private final long blockThreshold;
    private final long blockMinutes;
    private final boolean uaCheckEnabled;

    public RateLimitFilter(StringRedisTemplate redis, ObjectMapper objectMapper,
                           boolean enabled, long globalPerMinute, long blockThreshold,
                           long blockMinutes, boolean uaCheckEnabled) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.enabled = enabled;
        this.globalPerMinute = globalPerMinute;
        this.blockThreshold = blockThreshold;
        this.blockMinutes = blockMinutes;
        this.uaCheckEnabled = uaCheckEnabled;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!enabled || shouldSkip(request)) {
            chain.doFilter(request, response);
            return;
        }
        String ip = clientIp(request);

        // IP 黑名单
        if (Boolean.TRUE.equals(redis.hasKey("blacklist:ip:" + ip))) {
            writeJson(response, HttpServletResponse.SC_FORBIDDEN, 403, "访问过于频繁，已被临时封禁");
            return;
        }

        // UA 校验（默认关闭）
        if (uaCheckEnabled && isBlank(request.getHeader("User-Agent"))) {
            writeJson(response, HttpServletResponse.SC_BAD_REQUEST, 400, "非法请求");
            return;
        }

        // 滑动窗口限流（以当前时刻为右端点，统计最近 60 秒内的请求数）
        long now = System.currentTimeMillis();
        String key = "ratelimit:" + ip;
        ZSetOperations<String, String> zset = redis.opsForZSet();
        // 剔除窗口外的历史请求，保证统计的是"最近 60 秒"
        zset.removeRangeByScore(key, 0, now - WINDOW_MS);
        zset.add(key, now + ":" + SEQ.incrementAndGet(), now);
        redis.expire(key, Duration.ofMillis(WINDOW_MS + 1000));
        Long size = zset.zCard(key);
        long count = size == null ? 1L : size;
        if (count > blockThreshold) {
            redis.opsForValue().set("blacklist:ip:" + ip, "blocked", Duration.ofMinutes(blockMinutes));
            writeJson(response, 429, 429, "访问过于频繁，已被临时封禁");
            return;
        }
        if (count > globalPerMinute) {
            writeJson(response, 429, 429, "请求过于频繁，请稍后再试");
            return;
        }
        chain.doFilter(request, response);
    }

    private boolean shouldSkip(HttpServletRequest request) {
        String uri = request.getRequestURI();
        // WebSocket 握手只发生一次，不参与 REST 限流；健康检查也跳过
        return uri.startsWith("/actuator") || uri.startsWith("/ws");
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private void writeJson(HttpServletResponse response, int status, int code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(Result.error(code, message)));
    }
}
