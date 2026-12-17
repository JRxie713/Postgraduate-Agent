package com.demo.scaffoldbackend.audit;

import com.demo.scaffoldbackend.common.result.Result;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.access.AccessDeniedException;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class AuditAopTest {
    public static class SampleController {
        public Result<Boolean> write() { return Result.success(true); }
    }

    @Configuration
    @EnableMethodSecurity
    @Import({AuditConfiguration.class, AuditController.class})
    static class Config {
        @Bean AuditStore store() { return mock(AuditStore.class); }
        @Bean SampleController sampleController() { return new SampleController(); }
    }

    @Test
    void actualSecurityAopCreatorCollectsWritesAndGuardsAdminLogAccess() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var request = new MockHttpServletRequest("PUT", "/api/user/7");
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, new MockHttpServletResponse()));
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("17", null,
                List.of(new SimpleGrantedAuthority("ROLE_STUDENT"))));
            context.getBean(SampleController.class).write();
            verify(context.getBean(AuditStore.class)).record(eq("OPERATION"), anyString(), eq("17"), eq("user"),
                eq("PUT /api/user/7"), eq("SUCCESS"), anyLong(), eq(""));
            assertThrows(AccessDeniedException.class, () -> context.getBean(AuditController.class)
                .list("OPERATION", "", "", "", "", null, null, 1));
        } finally {
            SecurityContextHolder.clearContext();
            RequestContextHolder.resetRequestAttributes();
        }
    }
}
