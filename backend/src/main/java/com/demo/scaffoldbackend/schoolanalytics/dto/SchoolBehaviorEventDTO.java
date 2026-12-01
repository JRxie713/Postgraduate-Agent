package com.demo.scaffoldbackend.schoolanalytics.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 前端埋点上报请求体
 *
 * <p>一次请求对应一条行为事件：浏览、搜索、收藏、取消收藏、对比、政策点击、停留。</p>
 */
@Data
public class SchoolBehaviorEventDTO {

    /** 触发行为的用户 ID */
    @NotNull(message = "用户 ID 不能为空")
    private Integer userId;

    /** 事件类型，服务端会统一转大写 */
    @NotBlank(message = "事件类型不能为空")
    private String eventType;

    /** 院校名称，政策点击类事件可为空 */
    private String schoolName;

    /** 专业名称 */
    private String majorName;

    /** 地区 */
    private String region;

    /** 来源页面标识，例如 recommend / compare / policy / heat */
    private String page;

    /** 客户端标识，默认 web */
    private String source;

    /** 停留时长（毫秒），STAY 事件使用 */
    private Integer durationMs;

    /** 扩展信息，JSON 字符串，原样落库 */
    private String extra;
}
