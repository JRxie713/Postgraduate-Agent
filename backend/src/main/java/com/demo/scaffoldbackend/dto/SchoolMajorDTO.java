package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 院校专业新增/更新请求体
 */
@Data
public class SchoolMajorDTO {

    /** 院校名称 */
    @NotBlank(message = "院校名称不能为空")
    @Size(max = 100, message = "院校名称不能超过 100 个字符")
    private String school;

    /** 专业名称 */
    @NotBlank(message = "专业名称不能为空")
    @Size(max = 100, message = "专业名称不能超过 100 个字符")
    private String major;

    /** 招生人数 */
    @Min(value = 0, message = "招生人数不能为负数")
    private Integer enrollNum;

    /** 报录比 */
    @DecimalMin(value = "0", message = "报录比不能为负数")
    private Double ratio;

    /** 分数线 */
    @DecimalMin(value = "0", message = "分数线不能为负数")
    private Double scoreLine;

    /** 考试科目 */
    @Size(max = 200, message = "考试科目不能超过 200 个字符")
    private String examSubjects;

    /** 参考书目 */
    @Size(max = 500, message = "参考书目不能超过 500 个字符")
    private String refBooks;
}
