package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 主观题 AI 批改请求体
 */
@Data
public class AiGradeDTO {

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 模考ID */
    private Integer mockExamId;

    /** 试卷ID */
    private Integer paperId;

    /** 题目ID */
    private Integer questionId;

    /** 用户答案 */
    @NotBlank(message = "用户答案不能为空")
    @Size(max = 20000, message = "答案不能超过 20000 个字符")
    private String userAnswer;

    /** 批改严格度：NORMAL / STRICT */
    @Pattern(regexp = "^$|^(NORMAL|STRICT)$", message = "批改严格度只能是 NORMAL 或 STRICT")
    private String strict;
}
