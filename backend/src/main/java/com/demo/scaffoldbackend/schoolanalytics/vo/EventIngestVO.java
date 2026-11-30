package com.demo.scaffoldbackend.schoolanalytics.vo;

import lombok.Data;

/**
 * 埋点上报后的处理结果
 *
 * <p>前端据此区分三种情况：正常入队、被采样丢弃、埋点被管理员关闭。</p>
 */
@Data
public class EventIngestVO {

    /** 是否成功进入统计链路 */
    private Boolean accepted;

    /** 事件 ID，便于和日志 / Kafka 消息对账 */
    private String eventId;

    /** 事件类型 */
    private String eventType;

    /** 处理结果说明：queued / sampled_out / disabled */
    private String reason;

    /** 本次使用的日志级别，便于验证动态配置是否生效 */
    private String logLevel;
}
