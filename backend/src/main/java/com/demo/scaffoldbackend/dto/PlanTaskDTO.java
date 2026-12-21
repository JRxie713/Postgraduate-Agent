package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 计划任务新增/更新请求体
 */
@Data
public class PlanTaskDTO {

    /** 计划ID */
    @NotNull(message = "请选择所属计划")
    @Positive(message = "计划ID必须为正数")
    private Integer planId;

    /** 任务名称 */
    @NotBlank(message = "任务名称不能为空")
    @Size(max = 100, message = "任务名称不能超过 100 个字符")
    private String taskName;

    /** 考试科目 */
    @Size(max = 50, message = "考试科目不能超过 50 个字符")
    private String taskSubject;

    /** 章节 */
    @Size(max = 100, message = "章节不能超过 100 个字符")
    private String chapter;

    /** 截止时间 */
    private LocalDateTime dueDate;

    /** 任务状态 */
    private String taskStatus;

    /** 是否超时 */
    private Boolean isTimeout;
}
