package com.demo.scaffoldbackend.mock.vo;

import lombok.Data;

/**
 * 答案保存结果
 */
@Data
public class MockAnswerSaveVO {

    /** 题目ID */
    private Integer questionId;

    /** 已保存答案 */
    private String userAnswer;

    /** 是否保存成功 */
    private Boolean saved;

    /** 保存时间 */
    private String answerTime;
}
