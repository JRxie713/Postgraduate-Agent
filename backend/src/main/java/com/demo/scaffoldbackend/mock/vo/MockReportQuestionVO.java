package com.demo.scaffoldbackend.mock.vo;

import lombok.Data;

import java.util.List;

/**
 * 成绩报告中的单题结果
 */
@Data
public class MockReportQuestionVO {

    /** 题目ID */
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

    /** 用户答案 */
    private String userAnswer;

    /** 客观题是否正确；主观题为空 */
    private Boolean correct;

    /** 本题得分 */
    private Double scoreObtain;

    /** 本题满分 */
    private Double maxScore;

    /** 解析 */
    private String analysis;

    /** 主观题评语 */
    private String aiComment;

    /** 主观题改进建议 */
    private String improvement;

    /** 评分来源：AI / RULE */
    private String gradeSource;

    /** 主观题上传图片地址 */
    private String imageUrl;

    /** 主观题 OCR 文本 */
    private String ocrText;
}
