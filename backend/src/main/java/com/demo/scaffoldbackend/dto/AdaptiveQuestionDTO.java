package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 自适应出题请求体
 */
@Data
public class AdaptiveQuestionDTO {

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 考试科目 */
    @NotBlank(message = "考试科目不能为空")
    @Size(max = 50, message = "考试科目不能超过 50 个字符")
    private String examSubject;

    /** 当前难度 */
    private String currentDifficulty;

    /** 知识点 */
    @Size(max = 100, message = "知识点不能超过 100 个字符")
    private String knowledgePoint;

    /** 已答数量 */
    @Min(value = 0, message = "已答数量不能为负数")
    private Integer answeredCount;

    /** 计划题量 */
    @Min(value = 1, message = "计划题量至少为 1")
    @Max(value = 200, message = "计划题量不能超过 200")
    private Integer planCount;

    /** 排除题目ID */
    @Size(max = 500, message = "排除题目不能超过 500 个")
    private List<Integer> excludeQuestionIds;
}
