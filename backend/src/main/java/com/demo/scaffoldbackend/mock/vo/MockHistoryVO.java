package com.demo.scaffoldbackend.mock.vo;

import lombok.Data;

/**
 * 历史模考记录
 */
@Data
public class MockHistoryVO {

    /** 模考记录ID */
    private Integer examId;

    /** 试卷ID */
    private Integer paperId;

    /** 试卷名称 */
    private String paperName;

    /** 考试科目 */
    private String examSubject;

    /** 总得分 */
    private Double score;

    /** 试卷总分 */
    private Double totalScore;

    /** 考试状态 */
    private String examStatus;

    /** 开考时间 */
    private String startTime;

    /** 交卷时间 */
    private String submitTime;

    /** 客观题得分 */
    private Double objectiveScore;

    /** 主观题得分 */
    private Double subjectiveScore;
}
