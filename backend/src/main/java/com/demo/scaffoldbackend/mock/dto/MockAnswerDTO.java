package com.demo.scaffoldbackend.mock.dto;

import lombok.Data;

/**
 * 自动保存答案入参
 */
@Data
public class MockAnswerDTO {

    /** 题目快照ID */
    private Integer questionId;

    /** 用户答案；多选题用英文逗号连接，例如 A,C */
    private String userAnswer;
}
