package com.demo.scaffoldbackend.mock.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 自动保存答案入参
 */
@Data
public class MockAnswerDTO {

    /** 题目快照ID */
    @NotNull(message = "题目ID不能为空")
    @Positive(message = "题目ID必须为正数")
    private Integer questionId;

    /** 用户答案；多选题用英文逗号连接，例如 A,C */
    @Size(max = 5000, message = "答案长度不能超过 5000 个字符")
    private String userAnswer;
}
