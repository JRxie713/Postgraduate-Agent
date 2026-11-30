package com.demo.scaffoldbackend.schoolanalytics.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 订阅请求：院校订阅、地区订阅、政策类型订阅
 */
@Data
public class SubscriptionDTO {

    @NotNull(message = "用户 ID 不能为空")
    private Integer userId;

    /** SCHOOL / REGION / POLICY_TYPE */
    @NotBlank(message = "订阅类型不能为空")
    private String subscribeType;

    /** 院校名 / 地区名 / 政策类型 */
    @NotBlank(message = "订阅目标不能为空")
    private String targetKey;

    /** 进一步过滤政策类型，可为空 */
    private String noticeType;
}
