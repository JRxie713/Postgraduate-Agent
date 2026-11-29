package com.demo.scaffoldbackend.schoolanalytics.vo;

import lombok.Data;

import java.util.List;

/**
 * 热度趋势（按分钟桶返回最近一段时间的走势）
 */
@Data
public class HeatTrendVO {

    /** 院校名称 */
    private String school;

    /** 分钟级趋势点，按时间升序 */
    private List<Point> points;

    /** 当前累计热度 */
    private Double totalScore;

    /** 趋势方向：UP / DOWN / FLAT */
    private String direction;

    @Data
    public static class Point {

        /** 时间标签，例如 15:32 */
        private String minute;

        private Long viewCount;

        private Long favoriteCount;

        private Long compareCount;

        /** 该分钟窗口新增热度 */
        private Double score;
    }
}
