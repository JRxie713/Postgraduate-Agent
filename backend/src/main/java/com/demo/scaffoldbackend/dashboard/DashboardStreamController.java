package com.demo.scaffoldbackend.dashboard;

import com.demo.scaffoldbackend.config.JwtUtil;
import com.demo.scaffoldbackend.controller.DashboardController;
import com.demo.scaffoldbackend.learning.LearningStatisticsService;
import com.demo.scaffoldbackend.learning.StudyTime;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import jakarta.servlet.http.HttpServletResponse;

import java.time.YearMonth;
import java.util.function.BooleanSupplier;

@RestController
@RequestMapping("/api/realtime")
public class DashboardStreamController {
    private final DashboardEvents events;
    private final DashboardController dashboard;
    private final LearningStatisticsService learning;
    private final JwtUtil jwt;
    private final StringRedisTemplate redis;

    public DashboardStreamController(DashboardEvents events, DashboardController dashboard,
        LearningStatisticsService learning, JwtUtil jwt, StringRedisTemplate redis) {
        this.events = events;
        this.dashboard = dashboard;
        this.learning = learning;
        this.jwt = jwt;
        this.redis = redis;
    }

    @GetMapping(value = "/admin", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public SseEmitter admin(Authentication auth, @RequestHeader("Authorization") String authorization,
        HttpServletResponse response) {
        headers(response);
        return events.connect(dashboard::adminSummary, authorized(auth, authorization));
    }

    @GetMapping(value = "/learning", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasRole('STUDENT')")
    public SseEmitter learning(Authentication auth, @RequestHeader("Authorization") String authorization,
        @RequestParam(defaultValue = "7") int days, @RequestParam(required = false) String month,
        HttpServletResponse response) {
        YearMonth selected;
        try {
            selected = month == null ? YearMonth.from(StudyTime.today()) : YearMonth.parse(month);
        } catch (java.time.DateTimeException failure) {
            throw new com.demo.scaffoldbackend.common.exception.BusinessException(400, "月份格式应为 yyyy-MM");
        }
        int userId = Integer.parseInt(auth.getName());
        headers(response);
        return events.connect(() -> learning.summary(userId, days, selected), authorized(auth, authorization));
    }

    private BooleanSupplier authorized(Authentication auth, String authorization) {
        String token = authorization.substring(7);
        String userId = auth.getName();
        return () -> {
            try {
                if (!userId.equals(jwt.parse(token).getSubject())) {
                    return false;
                }
            } catch (RuntimeException failure) {
                return false;
            }
            return token.equals(redis.opsForValue().get("auth:session:" + userId));
        };
    }

    private void headers(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-cache, no-transform");
        response.setHeader("X-Accel-Buffering", "no");
    }
}
