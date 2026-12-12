package com.demo.scaffoldbackend.config;

import com.demo.scaffoldbackend.learning.*;
import com.demo.scaffoldbackend.service.RbacService;
import com.demo.scaffoldbackend.common.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** Production SecurityConfig, JWT filter and method security; external services mocked. */
class SecurityChainTest {
    AnnotationConfigWebApplicationContext context;
    MockMvc mvc;
    @Configuration
    @EnableWebMvc
    @Import(SecurityConfig.class)
    static class TestConfig {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
        @Bean JwtUtil jwtUtil() { return new JwtUtil(); }
        @Bean StringRedisTemplate redis() { return mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS); }
        @Bean RbacService rbac() { return mock(RbacService.class); }
        @Bean LearningSessionService sessions() { return mock(LearningSessionService.class); }
        @Bean LearningStatisticsService stats() { return mock(LearningStatisticsService.class); }
        @Bean LearningController controller(LearningSessionService s, LearningStatisticsService t) {
            return new LearningController(s,t);
        }
        @Bean GlobalExceptionHandler errors() { return new GlobalExceptionHandler(); }
    }
    @BeforeEach void setup() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
            "security.jwt.secret=course-chain-secret-012345678901234567890123456789",
            "security.jwt.access-expire=3600", "security.rate-limit.enabled=false");
        context.register(TestConfig.class); context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class)).build();
    }
    @AfterEach void cleanup() {
        SecurityContextHolder.clearContext(); if(context != null) context.close();
    }
    String token(String role) {
        var token = context.getBean(JwtUtil.class).issueAccess(7,role);
        when(context.getBean(StringRedisTemplate.class).opsForValue().get("auth:session:7")).thenReturn(token);
        when(context.getBean(RbacService.class).permissionsOf(7,role)).thenReturn(Set.of());
        return token;
    }
    @Test void anonymousRequestReturnsHttp401() throws Exception {
        var r = mvc.perform(get("/api/learning/sessions/current")).andReturn().getResponse();
        assertEquals(401,r.getStatus());
        assertEquals(401,new ObjectMapper().readTree(r.getContentAsString()).get("code").asInt());
    }
    @Test void studentCanAccessLearningEndpoint() throws Exception {
        var r = mvc.perform(get("/api/learning/sessions/current").header("Authorization","Bearer "+token("STUDENT")))
            .andReturn().getResponse();
        assertEquals(200,new ObjectMapper().readTree(r.getContentAsString()).get("code").asInt());
        verify(context.getBean(LearningSessionService.class)).current(7);
    }
    @Test void teacherIsRejectedByMethodSecurity() throws Exception {
        var r = mvc.perform(get("/api/learning/sessions/current").header("Authorization","Bearer "+token("TEACHER")))
            .andReturn().getResponse();
        assertEquals(403,new ObjectMapper().readTree(r.getContentAsString()).get("code").asInt());
        verifyNoInteractions(context.getBean(LearningSessionService.class));
    }
    @Test void invalidTokenReturnsHttp401() throws Exception {
        assertEquals(401,mvc.perform(get("/api/learning/sessions/current")
            .header("Authorization","Bearer invalid")).andReturn().getResponse().getStatus());
    }
}
