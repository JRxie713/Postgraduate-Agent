package com.demo.scaffoldbackend.schoolanalytics.vo;

import lombok.Data;

import java.util.List;

/**
 * 用户实时行为画像
 *
 * <p>由 Kafka 流式计算消费端增量维护在 Redis 中，代表「最近 1 天的兴趣特征」。</p>
 */
@Data
public class BehaviorProfileVO {

    private Integer userId;

    /** 最近一次成功更新该用户行为特征的时间（毫秒） */
    private Long updatedAt;

    /** 浏览院校次数 */
    private Long viewCount;

    /** 搜索次数 */
    private Long searchCount;

    /** 收藏次数 */
    private Long favoriteCount;

    /** 对比次数 */
    private Long compareCount;

    /** 政策点击次数 */
    private Long policyClickCount;

    /** 累计停留秒数 */
    private Long staySeconds;

    /** 活跃度得分 0~100 */
    private Integer activeScore;

    /** 活跃度标签：高活跃 / 稳定关注 / 轻度浏览 */
    private String activeLabel;

    /** 最近关注的院校 Top3 */
    private List<TopSchool> topSchools;

    @Data
    public static class TopSchool {

        private String school;

        /** 兴趣得分，收藏/对比权重更高 */
        private Double score;
    }
}
