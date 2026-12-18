package com.demo.scaffoldbackend.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * XSS 主动拦截过滤器。
 *
 * <p>对 URL 查询参数与常见请求头做危险载荷检测：命中脚本标签、javascript 伪协议、
 * 事件属性注入等特征时直接返回 400，不进入业务逻辑。响应侧依靠 Vue 模板默认转义，
 * 形成「输入拦截 + 输出转义」双重防护。</p>
 *
 * <p>只检查查询参数不读请求体，避免破坏 JSON 与分片上传的输入流；JSON 字段的
 * 非法字符由 Bean Validation 与前端转义共同兜底。</p>
 */
@Component
@Order(1)
public class XssFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(XssFilter.class);

    private static final Pattern[] DANGEROUS = {
            Pattern.compile("<\\s*script", Pattern.CASE_INSENSITIVE),
            Pattern.compile("javascript\\s*:", Pattern.CASE_INSENSITIVE),
            Pattern.compile("vbscript\\s*:", Pattern.CASE_INSENSITIVE),
            Pattern.compile("on(error|load|click|mouseover|focus)\\s*=", Pattern.CASE_INSENSITIVE),
            Pattern.compile("<\\s*(iframe|object|embed|svg)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\.\\./|\\.\\.\\\\")
    };

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        for (Map.Entry<String, String[]> entry : request.getParameterMap().entrySet()) {
            for (String value : entry.getValue()) {
                if (isDangerous(value)) {
                    log.warn("XSS 拦截：path={}, param={}, value={}",
                            request.getRequestURI(), entry.getKey(), abbreviate(value));
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write("{\"code\":400,\"message\":\"请求参数包含非法字符\",\"data\":null}");
                    return;
                }
            }
        }
        String userAgent = request.getHeader("User-Agent");
        if (isDangerous(userAgent)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":400,\"message\":\"请求头非法\",\"data\":null}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean isDangerous(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        String text = value.toLowerCase(Locale.ROOT);
        for (Pattern pattern : DANGEROUS) {
            if (pattern.matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    private String abbreviate(String value) {
        return value.length() <= 60 ? value : value.substring(0, 60) + "...";
    }
}
