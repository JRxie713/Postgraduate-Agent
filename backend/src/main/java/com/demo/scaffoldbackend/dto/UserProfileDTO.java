package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 备考画像新增/更新请求体
 */
@Data
public class UserProfileDTO {

    /** 用户ID */
    private Integer userId;

    /** 本科专业 */
    @Size(max = 100, message = "本科专业不能超过 100 个字符")
    private String undergradMajor;

    /** 目标院校 */
    @Size(max = 100, message = "目标院校不能超过 100 个字符")
    private String targetSchool;

    /** 目标专业 */
    @Size(max = 100, message = "目标专业不能超过 100 个字符")
    private String targetMajor;

    /** 目标地区 */
    @Size(max = 100, message = "目标地区不能超过 100 个字符")
    private String targetRegion;

    /** 考研年份 */
    @Min(value = 2000, message = "考研年份不合法")
    @Max(value = 2100, message = "考研年份不合法")
    private Integer examYear;

    /** 基础评测分 */
    @DecimalMin(value = "0", message = "基础评测分不能为负数")
    @DecimalMax(value = "1000", message = "基础评测分超出合理范围")
    private Double baseScore;

    /** 预估分数 */
    @DecimalMin(value = "0", message = "预估分数不能为负数")
    @DecimalMax(value = "1000", message = "预估分数超出合理范围")
    private Double predictScore;

    /** 择校偏好 */
    @Size(max = 50, message = "择校偏好不能超过 50 个字符")
    private String difficultyPref;

    /** 薄弱点 */
    @Size(max = 1000, message = "薄弱点不能超过 1000 个字符")
    private String weakPoints;

    /** 备考阶段 */
    @Size(max = 50, message = "备考阶段不能超过 50 个字符")
    private String examStage;

    /** 情绪状态 */
    @Size(max = 50, message = "情绪状态不能超过 50 个字符")
    private String emotionState;
}
