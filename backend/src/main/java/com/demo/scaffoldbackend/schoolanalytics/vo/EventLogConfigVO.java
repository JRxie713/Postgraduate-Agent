package com.demo.scaffoldbackend.schoolanalytics.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 埋点日志配置展示对象
 */
@Data
public class EventLogConfigVO {

    private Long id;

    private String eventType;

    private Boolean enabled;

    private Double sampleRate;

    private String logLevel;

    private String description;

    private String updateBy;

    private LocalDateTime updateTime;
}
