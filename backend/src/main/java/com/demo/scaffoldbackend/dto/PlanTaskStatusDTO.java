package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 计划任务状态更新请求体
 */
@Data
public class PlanTaskStatusDTO {

    /** 任务状态 */
    @NotBlank(message = "任务状态不能为空")
    @Pattern(regexp = "^(?i)TODO|DONE$", message = "任务状态只能是 TODO 或 DONE")
    private String taskStatus;
}
