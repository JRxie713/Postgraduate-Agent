package com.demo.scaffoldbackend.schoolanalytics.vo;

import lombok.Data;

import java.util.List;

/**
 * 单条择校推荐结果
 */
@Data
public class RecommendItemVO {

    /** 院校专业主键 */
    private Integer id;

    /** 院校名称 */
    private String school;

    /** 专业名称 */
    private String major;

    /** 院校层次：985 / 211 / 双一流 / 普通 */
    private String schoolLevel;

    /** 地区 */
    private String region;

    /** 往年复试线 */
    private Double scoreLine;

    /** 报录比 */
    private Double ratio;

    /** 招生人数 */
    private Integer enrollNum;

    /** 预估分与复试线的差值 */
    private Integer scoreGap;

    /** 分档：冲 / 稳 / 保 */
    private String riskLevel;

    /** 上岸概率下限（0~1） */
    private Double probabilityLow;

    /** 上岸概率上限（0~1） */
    private Double probabilityHigh;

    /** 实时热度分 */
    private Double heatScore;

    /** 行为兴趣分 0~100，与录取概率无关 */
    private Double behaviorScore;

    /** 同档排序分 */
    private Double recommendationScore;

    /** 推荐理由 */
    private List<String> reasons;

    /** 风险提示 */
    private List<String> risks;

    /** 考试科目 */
    private String examSubjects;
}
