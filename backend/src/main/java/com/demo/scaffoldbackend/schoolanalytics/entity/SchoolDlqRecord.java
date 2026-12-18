package com.demo.scaffoldbackend.schoolanalytics.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 死信事件持久化记录（第 5 组新增）
 *
 * <p>消费重试达到上限的坏消息会先转发到死信主题；本实体对应死信主题的落库表
 * {@code school_dlq_event}，让死信不再只停留在 Kafka：可在链路页面查询错误原因、
 * 查看重试次数，并在问题修复后把原始载荷重新投回主主题做补偿重放。</p>
 */
@Data
@TableName("school_dlq_event")
public class SchoolDlqRecord {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 事件唯一 ID，与行为事件表对齐，作为死信去重幂等键 */
    private String eventId;

    /** 触发行为的用户 ID，可为空 */
    private Integer userId;

    /** 事件类型：VIEW / SEARCH / FAVORITE / UNFAVORITE / COMPARE / POLICY_CLICK / STAY */
    private String eventType;

    /** 院校名称，可为空 */
    private String schoolName;

    /** 原始 Kafka 消息载荷（行为事件 JSON），重放时原样投回主主题 */
    private String payload;

    /** 落库/聚合失败时记录的异常原因，便于事后排查 */
    private String error;

    /** 进入死信前已经重试的次数 */
    private Integer retryCount;

    /** 是否已补偿重放回主主题：0 未重放，1 已重放 */
    private Integer replayed;

    /** 进入死信的时间 */
    private LocalDateTime failedAt;

    /** 入库时间 */
    private LocalDateTime createTime;
}
