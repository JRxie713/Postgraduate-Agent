package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 智能组卷请求体
 */
@Data
public class AiPaperGenerateDTO {

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 试卷名称 */
    @NotBlank(message = "试卷名称不能为空")
    @Size(max = 100, message = "试卷名称不能超过 100 个字符")
    private String paperName;

    /** 考试科目 */
    @NotBlank(message = "考试科目不能为空")
    @Size(max = 50, message = "考试科目不能超过 50 个字符")
    private String examSubject;

    /** 试卷总分 */
    @Min(value = 1, message = "试卷总分至少为 1")
    private Integer totalScore;

    /** 题目数量 */
    @Min(value = 1, message = "题目数量至少为 1")
    @Max(value = 200, message = "题目数量不能超过 200")
    private Integer questionCount;

    /** 章节范围 */
    @Size(max = 50, message = "章节范围不能超过 50 个")
    private List<String> chapters;

    /** 知识点范围 */
    @Size(max = 100, message = "知识点范围不能超过 100 个")
    private List<String> knowledgePoints;

    /** 题型范围 */
    @Size(max = 10, message = "题型范围不能超过 10 个")
    private List<String> qTypes;

    /** 难度分布 */
    private Map<String, Double> difficultyDist;

    /** 排除最近天数内做过的题 */
    private Integer excludeRecentDays;

    /** 是否保存为试卷 */
    private Boolean saveAsPaper;
}
