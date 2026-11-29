package com.demo.scaffoldbackend.schoolanalytics.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 择校推荐条件
 */
@Data
public class RecommendQueryDTO {

    /** 当前用户，用于把实时行为画像带进推荐理由 */
    private Integer userId;

    /** 目标专业，必填，支持模糊匹配 */
    @NotBlank(message = "目标专业不能为空")
    private String major;

    /** 意向地区，例如 四川 / 北京，空表示不限 */
    private String region;

    /** 预估初试分数 */
    @NotNull(message = "预估分数不能为空")
    private Integer score;

    /** 院校层次偏好：985 / 211 / 双一流 / 普通，空表示不限 */
    private String schoolLevel;

    /** 风险偏好：保守 / 均衡 / 激进 */
    private String riskPreference;

    /** 每档最多返回数量 */
    private Integer limit;
}
