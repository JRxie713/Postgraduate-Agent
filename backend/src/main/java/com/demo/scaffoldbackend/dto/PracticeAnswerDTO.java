package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 客观题作答请求体
 */
@Data
public class PracticeAnswerDTO {

    /** 题目ID（exam_question.id） */
    @NotNull(message = "题目ID不能为空")
    @Positive(message = "题目ID必须为正数")
    private Integer questionId;

    /** 用户答案，如 A / AB / 选项文本 */
    @NotBlank(message = "答案不能为空")
    @Size(max = 2000, message = "答案长度不能超过 2000 个字符")
    private String userAnswer;
}
