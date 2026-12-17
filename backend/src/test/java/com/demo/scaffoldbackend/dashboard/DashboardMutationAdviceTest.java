package com.demo.scaffoldbackend.dashboard;

import com.demo.scaffoldbackend.common.result.Result;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.http.server.ServletServerHttpRequest;

import static org.mockito.Mockito.*;

class DashboardMutationAdviceTest {
    @Test
    void onlySuccessfulRelevantWritesPublishInvalidations() {
        DashboardEvents events = mock(DashboardEvents.class);
        DashboardMutationAdvice advice = new DashboardMutationAdvice(events);
        write(advice, "GET", "/api/learning/summary", Result.success());
        write(advice, "POST", "/api/chat/messages", Result.success());
        write(advice, "PUT", "/api/learning/goal", Result.error(400, "invalid"));
        verifyNoInteractions(events);
        write(advice, "PUT", "/api/learning/goal", Result.success());
        write(advice, "POST", "/api/user/login", Result.success());
        write(advice, "POST", "/api/practice/submit", Result.success());
        verify(events, times(3)).changed();
    }

    private void write(DashboardMutationAdvice advice, String method, String path, Result<?> result) {
        advice.beforeBodyWrite(result, null, MediaType.APPLICATION_JSON, null,
            new ServletServerHttpRequest(new MockHttpServletRequest(method, path)), null);
    }
}
