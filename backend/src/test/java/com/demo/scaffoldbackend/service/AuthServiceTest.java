package com.demo.scaffoldbackend.service;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.config.JwtUtil;
import com.demo.scaffoldbackend.dto.LoginDTO;
import com.demo.scaffoldbackend.entity.User;
import com.demo.scaffoldbackend.mapper.UserMapper;
import com.demo.scaffoldbackend.service.impl.AuthServiceImpl;
import org.junit.jupiter.api.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class AuthServiceTest {
    UserMapper users = mock(UserMapper.class);
    StringRedisTemplate redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
    JwtUtil jwt = mock(JwtUtil.class);
    BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    AuthServiceImpl service = new AuthServiceImpl(users, encoder, jwt, redis,
        mock(CaptchaService.class), mock(SmsService.class), mock(EmailCodeService.class), mock(RbacService.class));
    @BeforeEach void setup() {
        ReflectionTestUtils.setField(service, "maxFail", 5);
        ReflectionTestUtils.setField(service, "lockMinutes", 3L);
    }
    LoginDTO login() { var d = new LoginDTO(); d.setUserName("student"); d.setPwd("test123"); return d; }
    User user(String status) {
        var u = new User(); u.setId(7); u.setUserName("student"); u.setPwd(encoder.encode("test123"));
        u.setUserRole("STUDENT"); u.setUserStatus(status); return u;
    }
    @Test void missingCredentialsRejectedBeforeDatabaseAccess() {
        assertEquals(400, assertThrows(BusinessException.class, () -> service.login(null)).getCode());
        verifyNoInteractions(users);
    }
    @Test void lockedAccountCannotAttemptPassword() {
        when(redis.getExpire("login:lock:student", TimeUnit.SECONDS)).thenReturn(90L);
        assertEquals(423, assertThrows(BusinessException.class, () -> service.login(login())).getCode());
        verifyNoInteractions(users);
    }
    @Test void wrongPasswordCountsFailure() {
        when(users.selectOne(any())).thenReturn(user("NORMAL"));
        when(redis.opsForValue().increment("login:fail:student")).thenReturn(1L);
        var dto = login(); dto.setPwd("incorrect");
        assertEquals(401, assertThrows(BusinessException.class, () -> service.login(dto)).getCode());
        verify(redis).expire("login:fail:student", Duration.ofMinutes(3));
        verifyNoInteractions(jwt);
    }
    @Test void fifthFailureLocksAccount() {
        when(redis.opsForValue().increment("login:fail:student")).thenReturn(5L);
        assertEquals(423, assertThrows(BusinessException.class, () -> service.login(login())).getCode());
        verify(redis.opsForValue()).set("login:lock:student", "locked", Duration.ofMinutes(3));
    }
    @Test void disabledAccountCannotReceiveTokens() {
        when(users.selectOne(any())).thenReturn(user("DISABLED"));
        assertEquals(403, assertThrows(BusinessException.class, () -> service.login(login())).getCode());
        verifyNoInteractions(jwt);
    }
    @Test void validPasswordCreatesSessionAndClearsFailures() {
        when(users.selectOne(any())).thenReturn(user("NORMAL"));
        when(jwt.issueAccess(7,"STUDENT")).thenReturn("access-test");
        when(jwt.issueRefresh(7)).thenReturn("refresh-test");
        when(jwt.getAccessExpire()).thenReturn(3600L);
        when(jwt.getRefreshExpire()).thenReturn(7200L);
        var result = service.login(login());
        assertEquals("access-test", result.getAccessToken());
        assertEquals("refresh-test", result.getRefreshToken());
        verify(redis).delete("login:fail:student");
        verify(redis.opsForValue()).set("auth:session:7", "access-test", Duration.ofSeconds(3600));
        verify(redis.opsForValue()).set("auth:refresh:refresh-test", "7", Duration.ofSeconds(7200));
    }
}
