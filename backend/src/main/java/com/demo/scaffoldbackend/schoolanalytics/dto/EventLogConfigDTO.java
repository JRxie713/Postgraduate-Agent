package com.demo.scaffoldbackend.schoolanalytics.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 埋点日志配置修改请求
 *
 * <p>只传需要修改的字段即可，未传字段沿用数据库中的现值。</p>
 */
@Data
public class EventLogConfigDTO {

    /** 事件类型，必填 */
    @NotBlank(message = "事件类型不能为空")
    private String eventType;

    /** 是否启用 */
    private Boolean enabled;

    /** 采样率 0~1 */
    private Double sampleRate;

    /** 日志级别 */
    private String logLevel;

    /** 配置说明 */
    private String description;

    /** 修改人 */
    private String updateBy;
}
