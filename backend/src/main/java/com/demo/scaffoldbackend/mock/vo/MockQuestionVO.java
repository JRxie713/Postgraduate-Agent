package com.demo.scaffoldbackend.mock.vo;

import lombok.Data;

import java.util.List;

/**
 * 答题页题目（不泄露参考答案）
 */
@Data
public class MockQuestionVO {

    /** 题目快照ID */
    private Integer id;

    /** 题号 */
    private Integer questionNo;

    /** 题型：SINGLE / MULTIPLE / JUDGE / SUBJECTIVE */
    private String qType;

    /** 题干 */
    private String questionText;

    /** 选项；主观题为空 */
    private List<MockOptionVO> options;

    /** 本题分值 */
    private Double score;

    /** 已保存的答案（用于中断续考） */
    private String userAnswer;

    /** 已上传图片地址（主观题） */
    private String imageUrl;
}
