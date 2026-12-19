package com.demo.scaffoldbackend.mock.vo;

import lombok.Data;

/**
 * 试卷列表项
 */
@Data
public class MockPaperVO {

    /** 试卷ID */
    private Integer id;

    /** 试卷名称 */
    private String paperName;

    /** 考试科目 */
    private String examSubject;

    /** 考试时长（分钟） */
    private Integer durationMinutes;

    /** 考试时长（秒） */
    private Integer durationSeconds;

    /** 试卷总分 */
    private Double totalScore;

    /** 试卷说明 */
    private String description;

    /** 题目数量 */
    private Integer questionCount;
}
