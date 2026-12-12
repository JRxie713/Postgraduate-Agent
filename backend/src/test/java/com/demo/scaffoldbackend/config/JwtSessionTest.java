package com.demo.scaffoldbackend.config;

import com.demo.scaffoldbackend.service.RbacService;
import org.junit.jupiter.api.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real signed tokens and production authentication filter; Redis/RBAC are simulated. */
class JwtSessionTest {
    JwtUtil jwt;
    StringRedisTemplate redis;
    RbacService rbac;

    @BeforeEach void setup() {
        SecurityContextHolder.clearContext();
        jwt = new JwtUtil();
        ReflectionTestUtils.setField(jwt, "secret", "course-test-secret-012345678901234567890123456789");
        ReflectionTestUtils.setField(jwt, "accessExpire", 3600L);
        ReflectionTestUtils.setField(jwt, "refreshExpire", 7200L);
        redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
        rbac = mock(RbacService.class);
        when(rbac.permissionsOf(7, "STUDENT")).thenReturn(Set.of("practice:read"));
    }
    @AfterEach void cleanup() { SecurityContextHolder.clearContext(); }

    void authenticate(String token) throws Exception {
        var request = new MockHttpServletRequest();
        if (token != null) request.addHeader("Authorization", "Bearer " + token);
        var chain = new MockFilterChain();
        new JwtAuthenticationFilter(jwt, redis, rbac).doFilter(request, new MockHttpServletResponse(), chain);
        assertNotNull(chain.getRequest(), "Filter must continue the request chain");
    }
    @Test void activeSessionAuthenticatesWithRoleAndPermissions() throws Exception {
        String token = jwt.issueAccess(7, "STUDENT");
        when(redis.opsForValue().get("auth:session:7")).thenReturn(token);
        authenticate(token);
        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(auth);
        assertEquals("7", auth.getName());
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_STUDENT")));
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("practice:read")));
    }
    @Test void loggedOutSessionCannotAuthenticate() throws Exception {
        authenticate(jwt.issueAccess(7, "STUDENT"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
    @Test void replacedSessionRejectsPreviousToken() throws Exception {
        when(redis.opsForValue().get("auth:session:7")).thenReturn(jwt.issueAccess(7, "STUDENT"));
        authenticate(jwt.issueAccess(7, "STUDENT"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
    @Test void refreshTokenCannotAuthenticateApiRequest() throws Exception {
        authenticate(jwt.issueRefresh(7));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verifyNoInteractions(rbac);
    }
    @Test void malformedTokenCannotAuthenticate() throws Exception {
        authenticate("invalid.token.value");
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
    @Test void expiredAccessTokenCannotAuthenticate() throws Exception {
        ReflectionTestUtils.setField(jwt, "accessExpire", -60L);
        authenticate(jwt.issueAccess(7, "STUDENT"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
    @Test void missingTokenRemainsAnonymous() throws Exception {
        authenticate(null);
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
    @Test void fileTicketRoundTripsAndRejectsAccessToken() {
        assertEquals("course/image.png", jwt.parseFileTicket(jwt.issueFileTicket("course/image.png", 60)));
        assertThrows(IllegalArgumentException.class, () -> jwt.parseFileTicket(jwt.issueAccess(7, "STUDENT")));
    }
    @Test void signingWithDifferentSecretIsRejected() {
        String token = jwt.issueAccess(7, "STUDENT");
        ReflectionTestUtils.setField(jwt, "secret", "different-course-secret-012345678901234567890123456789");
        assertThrows(io.jsonwebtoken.JwtException.class, () -> jwt.parse(token));
    }
}
