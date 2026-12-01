package com.demo.scaffoldbackend.mock.support;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 模考模块登录用户解析：JWT 过滤器把用户 ID 写入 principal 名称。
 */
public final class MockAuthUtil {

    private MockAuthUtil() {
    }

    /**
     * 获取当前登录用户 ID；未登录时抛出 401 业务异常。
     */
    public static Integer currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new BusinessException(401, "请先登录后再进行模考");
        }
        try {
            return Integer.valueOf(authentication.getName());
        } catch (NumberFormatException e) {
            throw new BusinessException(401, "登录状态异常，请重新登录");
        }
    }
}
