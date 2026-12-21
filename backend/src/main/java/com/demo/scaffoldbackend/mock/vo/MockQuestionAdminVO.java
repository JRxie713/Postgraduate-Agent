package com.demo.scaffoldbackend.mock.vo;

import lombok.Data;

import java.util.List;

/**
 * 教师组卷视角的题目详情（含答案与解析）
 */
@Data
public class MockQuestionAdminVO {

    /** 题目快照ID */
    private Integer id;

    /** 题号 */
    private Integer questionNo;

    /** 题型 */
    private String qType;

    /** 题干 */
    private String questionText;

    /** 选项 */
    private List<MockOptionVO> options;

    /** 参考答案 */
    private String referenceAnswer;

    /** 主观题评分关键词 */
    private String keywords;

    /** 本题分值 */
    private Double score;

    /** 解析 */
    private String analysis;
}
