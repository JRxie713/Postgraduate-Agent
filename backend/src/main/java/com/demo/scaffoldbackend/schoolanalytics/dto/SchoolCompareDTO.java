package com.demo.scaffoldbackend.schoolanalytics.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 院校横向对比请求
 */
@Data
public class SchoolCompareDTO {

    /** 对比人，用于记录对比行为 */
    private Integer userId;

    /** 参与对比的院校，最多 6 所 */
    @NotEmpty(message = "至少选择一所院校")
    private List<String> schoolNames;

    /** 对比维度限制的专业，空表示取该校第一条专业数据 */
    private String major;
}
