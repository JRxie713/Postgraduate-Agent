package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 题目新增/更新请求体
 */
@Data
public class ExamQuestionDTO {

    /** 试卷ID */
    @Positive(message = "试卷ID必须为正数")
    private Integer paperId;

    /** 题目内容ID */
    @NotNull(message = "题目内容ID不能为空")
    @Positive(message = "题目内容ID必须为正数")
    private Integer contentId;

    /** 考试科目 */
    @NotBlank(message = "考试科目不能为空")
    @Size(max = 50, message = "考试科目不能超过 50 个字符")
    private String examSubject;

    /** 所属章节 */
    @Size(max = 100, message = "章节不能超过 100 个字符")
    private String chapter;

    /** 知识点 */
    @Size(max = 100, message = "知识点不能超过 100 个字符")
    private String knowledgePoint;

    /** 题型 */
    @NotBlank(message = "题型不能为空")
    private String qType;

    /** 难度等级 */
    private String difficulty;

    /** 分值 */
    @DecimalMin(value = "0", message = "分值不能为负数")
    private Double score;
}
