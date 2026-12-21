package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 择校请求体（冲稳保推荐 / 院校对比共用）
 */
@Data
public class SchoolQueryDTO {

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 目标专业 */
    @Size(max = 100, message = "目标专业不能超过 100 个字符")
    private String targetMajor;

    /** 预估分数 */
    @DecimalMin(value = "0", message = "预估分数不能为负数")
    private Double predictScore;

    /** 难度偏好 */
    @Size(max = 50, message = "难度偏好不能超过 50 个字符")
    private String difficultyPref;

    /** 返回条数 */
    @Min(value = 1, message = "返回条数至少为 1")
    @Max(value = 100, message = "返回条数不能超过 100")
    private Integer limit;

    /** 对比的院校专业ID */
    @Size(max = 20, message = "单次最多对比 20 个院校专业")
    private List<Integer> schoolMajorIds;
}
