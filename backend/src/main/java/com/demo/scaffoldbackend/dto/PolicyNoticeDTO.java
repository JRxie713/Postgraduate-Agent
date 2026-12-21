package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 政策通知新增/更新请求体
 */
@Data
public class PolicyNoticeDTO {

    /** 通知标题 */
    @NotBlank(message = "通知标题不能为空")
    @Size(max = 200, message = "通知标题不能超过 200 个字符")
    private String title;

    /** 通知类型 */
    @Size(max = 50, message = "通知类型不能超过 50 个字符")
    private String noticeType;

    /** 信息来源 */
    @Size(max = 100, message = "信息来源不能超过 100 个字符")
    private String noticeSource;

    /** 生效时间 */
    private LocalDateTime effectTime;

    /** 标签 */
    @Size(max = 200, message = "标签不能超过 200 个字符")
    private String subTags;
}
