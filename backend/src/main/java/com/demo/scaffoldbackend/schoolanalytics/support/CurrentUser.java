package com.demo.scaffoldbackend.schoolanalytics.support;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 第 5 组接口的当前登录用户解析
 *
 * <p>JWT 过滤器把用户 ID 写入 Authentication#getName()，这里统一从安全上下文取名，
 * 禁止业务代码直接相信前端传来的 userId，避免学生冒充他人上报埋点、查画像或改订阅。</p>
 */
public final class CurrentUser {

    private CurrentUser() {
    }

    /** 当前登录用户 ID；未登录时返回 401 */
    public static Integer id() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getName())) {
            throw new BusinessException(401, "未登录或令牌已失效");
        }
        try {
            return Integer.valueOf(authentication.getName());
        } catch (NumberFormatException e) {
            throw new BusinessException(401, "登录用户信息异常");
        }
    }

    public static boolean isAdmin() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            if ("ROLE_ADMIN".equals(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 普通用户强制使用登录态里的 ID；管理员保留前端传入的 ID，便于排查演示数据。
     */
    public static Integer resolve(Integer requested) {
        if (isAdmin() && requested != null) {
            return requested;
        }
        return id();
    }

    /** 画像/订阅等个人数据只允许本人访问，管理员可查看任意用户 */
    public static void assertSelfOrAdmin(Integer target) {
        if (target == null) {
            throw new BusinessException(400, "缺少用户 ID");
        }
        if (!isAdmin() && !id().equals(target)) {
            throw new BusinessException(403, "只能查看自己的数据");
        }
    }
}
