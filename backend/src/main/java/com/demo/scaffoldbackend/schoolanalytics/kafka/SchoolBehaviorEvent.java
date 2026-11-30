package com.demo.scaffoldbackend.schoolanalytics.kafka;

import lombok.Data;

/**
 * 院校行为事件消息体（Kafka 传输对象）
 *
 * <p>只放必要的结构化字段，时间用毫秒时间戳，避免序列化时依赖日期模块配置。</p>
 */
@Data
public class SchoolBehaviorEvent {

    /** 事件唯一 ID，由接入层生成 */
    private String eventId;

    /** 用户 ID */
    private Integer userId;

    /** 事件类型 */
    private String eventType;

    /** 院校名称 */
    private String schoolName;

    /** 专业名称 */
    private String majorName;

    /** 地区 */
    private String region;

    /** 来源页面 */
    private String page;

    /** 客户端标识 */
    private String source;

    /** 停留时长（毫秒） */
    private Integer durationMs;

    /** 事件发生时间（epoch 毫秒） */
    private Long eventTime;

    /** 本次事件的加权热度，由接入层按事件类型计算，消费端直接累加 */
    private Integer weight;
}
