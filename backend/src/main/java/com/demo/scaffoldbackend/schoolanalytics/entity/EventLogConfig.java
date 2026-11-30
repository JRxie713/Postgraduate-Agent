package com.demo.scaffoldbackend.schoolanalytics.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 埋点日志动态配置表（第 5 组新增）
 *
 * <p>每一行控制一类事件：是否采集、采样率、输出日志级别。
 * 管理员修改后立即生效：被关闭的事件不再输出日志、不再进入 Kafka，
 * 因此也不会被流式计算统计；日志级别通过 log4j2 运行时热更新。</p>
 */
@Data
@TableName("event_log_config")
public class EventLogConfig {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 事件类型：VIEW / SEARCH / FAVORITE ... */
    private String eventType;

    /** 是否启用采集 */
    private Boolean enabled;

    /** 采样率 0~1，1 表示全量采集 */
    private Double sampleRate;

    /** 输出日志级别：TRACE / DEBUG / INFO / WARN / ERROR / OFF */
    private String logLevel;

    /** 配置说明 */
    private String description;

    /** 最后修改人 */
    private String updateBy;

    /** 记录修改时间 */
    private LocalDateTime updateTime;
}
