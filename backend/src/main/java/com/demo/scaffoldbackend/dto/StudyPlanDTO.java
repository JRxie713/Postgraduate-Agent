package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 学习计划新增/更新请求体
 */
@Data
public class StudyPlanDTO {

    /** 用户ID */
    private Integer userId;

    /** 计划周期 */
    @NotBlank(message = "请选择计划周期")
    @Size(max = 50, message = "计划周期不能超过 50 个字符")
    private String planCycle;

    /** 计划开始时间 */
    private LocalDateTime startDate;

    /** 计划结束时间 */
    private LocalDateTime endDate;

    /** 计划状态 */
    private String planStatus;

    /** 完成率 */
    @DecimalMin(value = "0", message = "完成率不能为负数")
    @DecimalMax(value = "100", message = "完成率不能超过 100")
    private Double completionRate;
}
