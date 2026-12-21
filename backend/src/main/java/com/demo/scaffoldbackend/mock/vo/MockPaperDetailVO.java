package com.demo.scaffoldbackend.mock.vo;

import lombok.Data;

import java.util.List;

/**
 * 教师试卷管理：试卷详情（含全部题目与答案）
 */
@Data
public class MockPaperDetailVO {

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

    /** 状态：DRAFT / ENABLED / DISABLED */
    private String status;

    /** 题目数量 */
    private Integer questionCount;

    /** 已产生的模考记录数：大于 0 时题目内容锁定，保护历史成绩 */
    private Integer examCount;

    /** 创建时间 */
    private String createTime;

    /** 更新时间 */
    private String updateTime;

    /** 题目列表 */
    private List<MockQuestionAdminVO> questions;
}
