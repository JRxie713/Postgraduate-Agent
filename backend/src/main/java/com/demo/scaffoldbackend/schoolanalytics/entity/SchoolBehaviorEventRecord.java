package com.demo.scaffoldbackend.schoolanalytics.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 院校行为埋点明细表（第 5 组新增）
 *
 * <p>由 Kafka 消费端异步写入，保存每一条被采集的行为事件，
 * 用于用户画像回溯、热度对账与数据补算，不参与实时查询的主链路。</p>
 */
@Data
@TableName("school_behavior_event")
public class SchoolBehaviorEventRecord {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 事件唯一 ID（Kafka 消息自带，用于消费重放时幂等去重） */
    private String eventId;

    /** 触发行为的用户 ID */
    private Integer userId;

    /** 事件类型：VIEW / SEARCH / FAVORITE / UNFAVORITE / COMPARE / POLICY_CLICK / STAY */
    private String eventType;

    /** 院校名称 */
    private String schoolName;

    /** 专业名称，可为空 */
    private String majorName;

    /** 地区，可为空 */
    private String region;

    /** 来源页面，便于区分埋点位置 */
    private String page;

    /** 客户端标识，例如 web / h5 */
    private String source;

    /** 停留时长（毫秒），仅 STAY 事件使用 */
    private Integer durationMs;

    /** 扩展字段，JSON 字符串 */
    private String extra;

    /** 事件发生时间 */
    private LocalDateTime eventTime;

    /** 入库时间 */
    private LocalDateTime createTime;
}
