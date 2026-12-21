package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 备考画像重算请求体
 */
@Data
public class ProfileRefreshDTO {

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 触发来源 */
    @Size(max = 50, message = "触发来源不能超过 50 个字符")
    private String trigger;

    /** 是否强制重算 */
    private Boolean force;
}
