package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 薄弱点专项卷请求体
 */
@Data
public class WeakPaperDTO {

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 考试科目 */
    @NotBlank(message = "考试科目不能为空")
    @Size(max = 50, message = "考试科目不能超过 50 个字符")
    private String examSubject;

    /** 题目数量 */
    @Min(value = 1, message = "题目数量至少为 1")
    @Max(value = 200, message = "题目数量不能超过 200")
    private Integer questionCount;

    /** 薄弱知识点数量 */
    @Min(value = 1, message = "薄弱知识点数量至少为 1")
    @Max(value = 50, message = "薄弱知识点数量不能超过 50")
    private Integer topWeakPoints;

    /** 是否包含错题 */
    private Boolean includeWrongQuestions;
}
