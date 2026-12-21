package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

/**
 * AI 生成学习计划请求体
 */
@Data
public class AiPlanGenerateDTO {

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 计划周期 */
    @NotBlank(message = "计划周期不能为空")
    @Size(max = 50, message = "计划周期不能超过 50 个字符")
    private String planCycle;

    /** 计划开始日期 */
    private LocalDate startDate;

    /** 计划结束日期 */
    private LocalDate endDate;

    /** 每日学习时长（小时） */
    @DecimalMin(value = "0.5", message = "每日学习时长至少 0.5 小时")
    @DecimalMax(value = "24", message = "每日学习时长不能超过 24 小时")
    private Double dailyHours;

    /** 重点科目 */
    @Size(max = 10, message = "重点科目不能超过 10 个")
    private List<String> focusSubjects;

    /** 是否自动创建任务 */
    private Boolean autoCreateTasks;
}
