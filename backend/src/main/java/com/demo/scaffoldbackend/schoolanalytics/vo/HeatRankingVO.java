package com.demo.scaffoldbackend.schoolanalytics.vo;

import lombok.Data;

/**
 * 热度排行榜的一行
 */
@Data
public class HeatRankingVO {

    /** 名次，从 1 开始 */
    private Integer rank;

    /** 院校名称 */
    private String school;

    /** 加权热度分 */
    private Double score;

    /** 今日浏览量 */
    private Long viewCount;

    /** 今日收藏量 */
    private Long favoriteCount;

    /** 今日对比量 */
    private Long compareCount;
}
