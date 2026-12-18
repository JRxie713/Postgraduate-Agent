package com.demo.scaffoldbackend.vo;

import lombok.Data;

import java.util.List;

/**
 * 令牌响应体
 */
@Data
public class TokenVO {

    /** 访问令牌 */
    private String accessToken;

    /** 刷新令牌 */
    private String refreshToken;

    /** 有效期（秒） */
    private Long expiresIn;

    /** 角色：STUDENT / TEACHER / ADMIN */
    private String userRole;

    /** 权限点列表（module:method），登录即返回，前端据此渲染菜单与按钮 */
    private List<String> permissions;
}
