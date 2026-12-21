package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 复试训练请求体（开启面试 / 提交作答共用）
 */
@Data
public class InterviewDTO {

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 专业 */
    @Size(max = 100, message = "专业不能超过 100 个字符")
    private String major;

    /** 题目数量 */
    @Min(value = 1, message = "题目数量至少为 1")
    @Max(value = 50, message = "题目数量不能超过 50")
    private Integer questionCount;

    /** 是否包含英语环节 */
    private Boolean includeEnglish;

    /** 难度 */
    private String difficulty;

    /** 复试记录ID */
    private Integer recordId;

    /** 作答音频地址 */
    @Size(max = 500, message = "音频地址不能超过 500 个字符")
    private String answerAudio;

    /** 作答文本 */
    @Size(max = 20000, message = "作答文本不能超过 20000 个字符")
    private String answerText;
}
