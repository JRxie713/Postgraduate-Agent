package com.demo.scaffoldbackend.learning;

import com.demo.scaffoldbackend.common.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Standalone HTTP contract/validation tests; does not load SecurityFilterChain. */
class LearningApiTest {
    LearningSessionService sessions = mock(LearningSessionService.class);
    LearningStatisticsService statistics = mock(LearningStatisticsService.class);
    MockMvc mvc;
    @BeforeEach void setup() {
        SecurityContextHolder.clearContext();
        mvc = MockMvcBuilders.standaloneSetup(new LearningController(sessions, statistics))
            .setControllerAdvice(new GlobalExceptionHandler()).build();
    }
    @AfterEach void cleanup() { SecurityContextHolder.clearContext(); }
    int code(String body) { return new ObjectMapper().readTree(body).get("code").asInt(); }
    void student() {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken("7", "test", java.util.List.of()));
    }
    @Test void validStartPassesCurrentUserAndReturnsData() throws Exception {
        student();
        when(sessions.start(7,"PRACTICE","数学",null,"course-owner-token"))
            .thenReturn(Map.of("id","session-test"));
        var response = mvc.perform(post("/api/learning/sessions").contentType("application/json")
            .content("{\"source\":\"PRACTICE\",\"subject\":\"数学\",\"ownerToken\":\"course-owner-token\"}"))
            .andReturn().getResponse();
        var body = new ObjectMapper().readTree(response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(200, body.get("code").asInt());
        assertEquals("session-test", body.get("data").get("id").asText());
        verify(sessions).start(7,"PRACTICE","数学",null,"course-owner-token");
    }
    @Test void shortOwnerTokenIsRejectedBeforeService() throws Exception {
        var response = mvc.perform(post("/api/learning/sessions").contentType("application/json")
            .content("{\"source\":\"PRACTICE\",\"ownerToken\":\"short\"}")).andReturn().getResponse();
        assertEquals(400,code(response.getContentAsString())); verifyNoInteractions(sessions);
    }
    @Test void goalOutsideBoundsIsRejected() throws Exception {
        for(int minutes : new int[]{0,721}) {
            var response = mvc.perform(put("/api/learning/goal").contentType("application/json")
                .content("{\"minutes\":"+minutes+"}")).andReturn().getResponse();
            assertEquals(400,code(response.getContentAsString()));
        }
        verifyNoInteractions(sessions);
    }
    @Test void malformedMonthReturnsBusinessError() throws Exception {
        var response = mvc.perform(get("/api/learning/summary").param("month","2026-99"))
            .andReturn().getResponse();
        assertEquals(400,code(response.getContentAsString())); verifyNoInteractions(statistics);
    }
    @Test void anonymousCurrentSessionIsRejected() throws Exception {
        var response = mvc.perform(get("/api/learning/sessions/current")).andReturn().getResponse();
        assertEquals(401,code(response.getContentAsString())); verifyNoInteractions(sessions);
    }
}
