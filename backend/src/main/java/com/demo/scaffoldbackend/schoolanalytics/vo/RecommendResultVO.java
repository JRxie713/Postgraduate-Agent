package com.demo.scaffoldbackend.schoolanalytics.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 冲稳保推荐结果
 */
@Data
public class RecommendResultVO {

    /** 冲：略高于当前水平，值得搏一把 */
    private List<RecommendItemVO> rush;

    /** 稳：分数匹配，录取概率中等偏上 */
    private List<RecommendItemVO> steady;

    /** 保：明显低于当前水平，作为兜底 */
    private List<RecommendItemVO> safe;

    /** 分数贴线过多、暂不建议的院校，仍然展示风险提示 */
    private List<RecommendItemVO> notRecommended;

    /** 本次推荐使用的用户实时行为画像 */
    private BehaviorProfileVO profile;

    /** 策略说明，直接展示给用户 */
    private String strategyNote;

    /** 生成时间 */
    private LocalDateTime generatedAt;
}
