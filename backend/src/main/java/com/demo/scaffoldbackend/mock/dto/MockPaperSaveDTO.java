package com.demo.scaffoldbackend.mock.dto;

import lombok.Data;

import java.util.List;

/**
 * 教师新建/编辑模考试卷入参。
 *
 * <p>questions 为 null 表示只更新试卷基本信息，不改动题目；
 * 传入数组则整卷覆盖题目（已有模考记录的试卷不允许改动题目）。</p>
 */
@Data
public class MockPaperSaveDTO {

    /** 试卷名称 */
    private String paperName;

    /** 考试科目 */
    private String examSubject;

    /** 考试时长（分钟） */
    private Integer durationMinutes;

    /** 可选考试时长（秒），设置后优先于分钟 */
    private Integer durationSeconds;

    /** 试卷说明 */
    private String description;

    /** 题目列表；null 表示本次不改题目 */
    private List<MockPaperQuestionDTO> questions;
}
