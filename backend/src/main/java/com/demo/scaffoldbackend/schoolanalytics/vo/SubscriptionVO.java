package com.demo.scaffoldbackend.schoolanalytics.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 订阅记录
 */
@Data
public class SubscriptionVO {

    private Long id;

    private Integer userId;

    /** SCHOOL / REGION / POLICY_TYPE */
    private String subscribeType;

    private String targetKey;

    private String noticeType;

    private Boolean enabled;

    private LocalDateTime createTime;
}
