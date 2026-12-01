package com.demo.scaffoldbackend.schoolanalytics.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 院校热度小时统计表（第 5 组新增）
 *
 * <p>Kafka 消费端按「院校 + 小时」做滚动窗口聚合，每 5 秒把窗口内增量
 * 刷入 Redis（实时看板）并合并进本表（持久化、支持历史回看与对账）。</p>
 */
@Data
@TableName("school_heat_stat")
public class SchoolHeatStat {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 院校名称 */
    private String schoolName;

    /** 统计小时（精确到小时，例如 2026-11-29 15:00:00） */
    private LocalDateTime statHour;

    /** 浏览量 */
    private Integer viewCount;

    /** 搜索量 */
    private Integer searchCount;

    /** 收藏量 */
    private Integer favoriteCount;

    /** 取消收藏量 */
    private Integer cancelCount;

    /** 对比量 */
    private Integer compareCount;

    /** 政策点击量 */
    private Integer policyClickCount;

    /** 累计停留秒数 */
    private Integer staySeconds;

    /** 加权热度分 */
    private Double heatScore;

    /** 记录创建时间 */
    private LocalDateTime createTime;

    /** 记录修改时间 */
    private LocalDateTime updateTime;
}
