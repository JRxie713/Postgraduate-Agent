package com.demo.scaffoldbackend.schoolanalytics.service;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.config.JwtUtil;
import com.demo.scaffoldbackend.schoolanalytics.dto.RecommendQueryDTO;
import com.demo.scaffoldbackend.schoolanalytics.vo.RecommendResultVO;
import jakarta.annotation.PreDestroy;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Authenticated SSE subscriptions; each node reads the shared Redis features, including after reconnect. */
@Service
public class RecommendationStreamService {
    private final SchoolRecommendService recommendations;
    private final StringRedisTemplate redis;
    private final JwtUtil jwt;
    private final ObjectMapper mapper;
    private final Map<String, Subscription> subscriptions = new ConcurrentHashMap<>();

    public RecommendationStreamService(SchoolRecommendService recommendations, StringRedisTemplate redis,
                                       JwtUtil jwt, ObjectMapper mapper) {
        this.recommendations = recommendations;
        this.redis = redis;
        this.jwt = jwt;
        this.mapper = mapper;
    }

    public synchronized SseEmitter subscribe(Integer userId, String token, RecommendQueryDTO query) {
        if (subscriptions.size() >= 256 || subscriptions.values().stream().filter(s -> s.userId.equals(userId)).count() >= 4) {
            throw new BusinessException(429, "实时推荐连接过多，请关闭多余页面后重试");
        }
        query.setUserId(userId);
        // Validate/query before returning an event stream, so normal HTTP errors still work.
        RecommendResultVO initial = recommendations.recommend(query);
        String id = UUID.randomUUID().toString();
        Subscription subscription = new Subscription(userId, token, query, new SseEmitter(120_000L));
        subscriptions.put(id, subscription);
        subscription.emitter.onCompletion(() -> subscriptions.remove(id, subscription));
        subscription.emitter.onTimeout(() -> close(id, subscription));
        subscription.emitter.onError(error -> subscriptions.remove(id, subscription));
        try {
            publish(subscription, initial);
        } catch (Exception e) {
            close(id, subscription);
        }
        return subscription.emitter;
    }

    /** Recompute from committed shared features every five seconds; send data only when it changes. */
    @Scheduled(fixedDelay = 5000, initialDelay = 5000)
    public void refresh() {
        subscriptions.forEach((id, subscription) -> {
            synchronized (subscription) {
                try {
                    if (!authorized(subscription)) {
                        send(subscription, "auth-expired", Map.of("message", "登录已失效，请重新登录"));
                        close(id, subscription);
                        return;
                    }
                    publish(subscription, recommendations.recommend(subscription.query));
                } catch (Exception e) {
                    // Retain the last valid result, and explicitly mark unavailable data rather than a false live signal.
                    try {
                        send(subscription, "unavailable", Map.of("message", "推荐数据暂不可用，正在重试"));
                    } catch (Exception disconnected) {
                        close(id, subscription);
                    }
                }
            }
        });
    }

    boolean authorized(Subscription subscription) {
        try {
            var claims = jwt.parse(subscription.token);
            if (!"access".equals(claims.get("type", String.class))
                    || !subscription.userId.toString().equals(claims.getSubject())) {
                return false;
            }
        } catch (Exception e) {
            return false;
        }
        // A Redis outage is unavailable data, not evidence that the user logged out.
        return subscription.token.equals(redis.opsForValue().get("auth:session:" + subscription.userId));
    }

    static String fingerprint(ObjectMapper mapper, RecommendResultVO result) throws Exception {
        return mapper.writeValueAsString(Arrays.asList(result.getRush(), result.getSteady(), result.getSafe(),
                result.getNotRecommended(), result.getProfile(), result.getStrategyNote()));
    }

    private void publish(Subscription subscription, RecommendResultVO result) throws Exception {
        String fingerprint = fingerprint(mapper, result);
        long featureUpdatedAt = result.getProfile() == null || result.getProfile().getUpdatedAt() == null
                ? 0L : result.getProfile().getUpdatedAt();
        if (!fingerprint.equals(subscription.fingerprint)) {
            send(subscription, "recommendation", Map.of("result", result, "updatedAt", System.currentTimeMillis(),
                    "featureUpdatedAt", featureUpdatedAt));
            subscription.fingerprint = fingerprint;
        }
        send(subscription, "heartbeat", Map.of("at", System.currentTimeMillis(), "featureUpdatedAt", featureUpdatedAt));
    }

    private void send(Subscription subscription, String event, Object data) throws Exception {
        subscription.emitter.send(SseEmitter.event().name(event).data(mapper.writeValueAsString(data)));
    }

    private void close(String id, Subscription subscription) {
        subscriptions.remove(id, subscription);
        subscription.emitter.complete();
    }

    @PreDestroy
    public void shutdown() {
        subscriptions.forEach(this::close);
    }

    static final class Subscription {
        final Integer userId;
        final String token;
        final RecommendQueryDTO query;
        final SseEmitter emitter;
        String fingerprint;

        Subscription(Integer userId, String token, RecommendQueryDTO query, SseEmitter emitter) {
            this.userId = userId;
            this.token = token;
            this.query = query;
            this.emitter = emitter;
        }
    }
}
