package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 任务学习指引请求体
 */
@Data
public class TaskExplainDTO {

    /** 任务ID */
    @NotNull(message = "任务ID不能为空")
    private Integer taskId;

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 讲解详细程度 */
    @Size(max = 20, message = "讲解详细程度不能超过 20 个字符")
    private String detailLevel;
}
