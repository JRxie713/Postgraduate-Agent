package com.demo.scaffoldbackend.dashboard;

import com.demo.scaffoldbackend.config.JwtUtil;
import com.demo.scaffoldbackend.controller.DashboardController;
import com.demo.scaffoldbackend.learning.LearningStatisticsService;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class DashboardStreamSecurityTest {
    @Configuration
    @EnableMethodSecurity
    static class Config {
        @Bean
        DashboardStreamController controller() {
            return new DashboardStreamController(mock(DashboardEvents.class), mock(DashboardController.class),
                mock(LearningStatisticsService.class), mock(JwtUtil.class), mock(StringRedisTemplate.class));
        }
    }

    @Test
    void studentCannotSubscribeToAdminStreamAndAdminCannotImpersonateStudent() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var controller = context.getBean(DashboardStreamController.class);
            var student = new UsernamePasswordAuthenticationToken("2", null,
                List.of(new SimpleGrantedAuthority("ROLE_STUDENT")));
            SecurityContextHolder.getContext().setAuthentication(student);
            assertThrows(AccessDeniedException.class, () ->
                controller.admin(student, "Bearer student-token", new MockHttpServletResponse()));
            var admin = new UsernamePasswordAuthenticationToken("1", null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
            SecurityContextHolder.getContext().setAuthentication(admin);
            assertThrows(AccessDeniedException.class, () ->
                controller.learning(admin, "Bearer admin-token", 7, "2026-12", new MockHttpServletResponse()));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
