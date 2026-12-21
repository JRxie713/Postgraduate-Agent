package com.demo.scaffoldbackend.mock.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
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
    @NotBlank(message = "试卷名称不能为空")
    @Size(max = 100, message = "试卷名称不能超过 100 个字符")
    private String paperName;

    /** 考试科目 */
    @NotBlank(message = "考试科目不能为空")
    @Size(max = 50, message = "考试科目不能超过 50 个字符")
    private String examSubject;

    /** 考试时长（分钟） */
    @Min(value = 1, message = "考试时长至少 1 分钟")
    @Max(value = 600, message = "考试时长不能超过 600 分钟")
    private Integer durationMinutes;

    /** 可选考试时长（秒），设置后优先于分钟 */
    @Min(value = 1, message = "考试时长至少 1 秒")
    @Max(value = 36000, message = "考试时长不能超过 36000 秒")
    private Integer durationSeconds;

    /** 试卷说明 */
    @Size(max = 500, message = "试卷说明不能超过 500 个字符")
    private String description;

    /** 题目列表；null 表示本次不改题目 */
    @Valid
    @Size(max = 200, message = "单份试卷题目不能超过 200 道")
    private List<MockPaperQuestionDTO> questions;
}
