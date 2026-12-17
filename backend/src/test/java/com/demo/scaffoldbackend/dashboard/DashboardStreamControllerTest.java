package com.demo.scaffoldbackend.dashboard;

import com.demo.scaffoldbackend.config.JwtUtil;
import com.demo.scaffoldbackend.controller.DashboardController;
import com.demo.scaffoldbackend.learning.LearningStatisticsService;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class DashboardStreamControllerTest {
    @Test
    @SuppressWarnings("unchecked")
    void learningSubscriptionUsesAuthenticatedUserAndSelectedCalendar() {
        DashboardEvents events = mock(DashboardEvents.class);
        LearningStatisticsService learning = mock(LearningStatisticsService.class);
        var controller = new DashboardStreamController(events, mock(DashboardController.class), learning,
            mock(JwtUtil.class), mock(StringRedisTemplate.class));
        Map<String, Object> ownData = Map.of("todaySeconds", 120);
        when(learning.summary(17, 30, YearMonth.of(2026, 12))).thenReturn(ownData);
        when(events.connect(any(), any())).thenAnswer(call -> {
            Supplier<Object> snapshot = call.getArgument(0);
            assertSame(ownData, snapshot.get());
            return new SseEmitter();
        });
        var response = new MockHttpServletResponse();
        controller.learning(new UsernamePasswordAuthenticationToken("17", null, List.of()),
            "Bearer private-token", 30, "2026-12", response);
        verify(learning).summary(17, 30, YearMonth.of(2026, 12));
        assertEquals("no", response.getHeader("X-Accel-Buffering"));
    }
}
