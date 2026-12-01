package com.demo.scaffoldbackend.schoolanalytics.vo;

import lombok.Data;

import java.util.List;

/**
 * 院校横向对比的一列
 */
@Data
public class SchoolCompareVO {

    private Integer id;

    private String school;

    private String major;

    /** 院校层次 */
    private String schoolLevel;

    private String region;

    private Double scoreLine;

    /** 报录比，越大竞争越激烈 */
    private Double ratio;

    private Integer enrollNum;

    private String examSubjects;

    private String refBooks;

    /** 实时热度分 */
    private Double heatScore;

    /** 风险标签：竞争激烈 / 名额偏少 / 相对友好 ... */
    private List<String> riskTags;
}
