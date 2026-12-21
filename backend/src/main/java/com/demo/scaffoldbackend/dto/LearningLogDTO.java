package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 学习日志新增/更新请求体
 */
@Data
public class LearningLogDTO {

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 记录时间 */
    private LocalDateTime logDate;

    /** 学习时长 */
    @Min(value = 1, message = "学习时长至少 1 分钟")
    @Max(value = 1440, message = "学习时长不能超过 1440 分钟")
    private Integer duration;

    /** 专注度 */
    @DecimalMin(value = "0", message = "专注度不能为负数")
    @DecimalMax(value = "100", message = "专注度不能超过 100")
    private Double focus;

    /** 情绪标签 */
    @Size(max = 50, message = "情绪标签不能超过 50 个字符")
    private String emotionTag;

    /** 是否打卡 */
    private Boolean checkIn;
}
