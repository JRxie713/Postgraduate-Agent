package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 试卷新增/更新请求体
 */
@Data
public class ExamPaperDTO {

    /** 试卷名 */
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

    /** 试卷类型 */
    private Integer paperType;
}
