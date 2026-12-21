package com.demo.scaffoldbackend.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 入学诊断提交请求体
 */
@Data
public class AiDiagnoseSubmitDTO {

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 试卷ID */
    @NotNull(message = "试卷ID不能为空")
    @Positive(message = "试卷ID必须为正数")
    private Integer paperId;

    /** 作答明细 */
    @Valid
    @NotEmpty(message = "作答明细不能为空")
    @Size(max = 200, message = "作答明细不能超过 200 条")
    private List<AnswerItem> answers;

    /**
     * 单题作答
     */
    @Data
    public static class AnswerItem {

        /** 题目ID */
        @NotNull(message = "题目ID不能为空")
        @Positive(message = "题目ID必须为正数")
        private Integer questionId;

        /** 用户答案 */
        @NotBlank(message = "答案不能为空")
        @Size(max = 5000, message = "答案不能超过 5000 个字符")
        private String userAnswer;
    }
}
