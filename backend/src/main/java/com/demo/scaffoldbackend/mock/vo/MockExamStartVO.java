package com.demo.scaffoldbackend.mock.vo;

import lombok.Data;

import java.util.List;

/**
 * 开始考试 / 续考返回结构
 */
@Data
public class MockExamStartVO {

    /** 模考记录ID */
    private Integer examId;

    /** 试卷ID */
    private Integer paperId;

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

    /** 开考时间 */
    private String startTime;

    /** 截止时间 */
    private String deadlineTime;

    /** 开考时间戳（毫秒），供前端倒计时使用 */
    private Long startEpochMillis;

    /** 截止时间戳（毫秒），供前端倒计时使用 */
    private Long deadlineEpochMillis;

    /** 考试状态 */
    private String examStatus;

    /** 题目列表 */
    private List<MockQuestionVO> questions;
}
