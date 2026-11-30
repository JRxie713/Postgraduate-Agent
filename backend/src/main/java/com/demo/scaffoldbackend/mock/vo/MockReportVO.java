package com.demo.scaffoldbackend.mock.vo;

import lombok.Data;

import java.util.List;

/**
 * 成绩报告
 */
@Data
public class MockReportVO {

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

    /** 客观题得分 */
    private Double objectiveScore;

    /** 客观题总分 */
    private Double objectiveTotalScore;

    /** 主观题得分 */
    private Double subjectiveScore;

    /** 主观题总分 */
    private Double subjectiveTotalScore;

    /** 客观题答对数量 */
    private Integer objectiveCorrectCount;

    /** 客观题数量 */
    private Integer objectiveQuestionCount;

    /** 客观题正确率（百分比，保留一位小数） */
    private Double objectiveAccuracy;

    /** 开考时间 */
    private String startTime;

    /** 交卷时间 */
    private String submitTime;

    /** 用时（分钟） */
    private Integer durationUsedMinutes;

    /** 结果摘要 */
    private String estimateRange;

    /** 整体评语 */
    private String overallComment;

    /** 逐题结果 */
    private List<MockReportQuestionVO> questions;
}
