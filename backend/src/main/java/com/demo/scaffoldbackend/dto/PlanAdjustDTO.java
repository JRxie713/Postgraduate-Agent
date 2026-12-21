package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 计划自适应调整请求体
 */
@Data
public class PlanAdjustDTO {

    /** 计划ID */
    @NotNull(message = "计划ID不能为空")
    private Integer planId;

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 调整原因 */
    @Size(max = 100, message = "调整原因不能超过 100 个字符")
    private String reason;

    /** 原因描述 */
    @Size(max = 500, message = "原因描述不能超过 500 个字符")
    private String reasonDesc;

    /** 调整策略 */
    @Size(max = 200, message = "调整策略不能超过 200 个字符")
    private String strategy;
}
