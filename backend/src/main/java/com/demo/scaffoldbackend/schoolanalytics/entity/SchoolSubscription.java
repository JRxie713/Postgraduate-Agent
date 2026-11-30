package com.demo.scaffoldbackend.schoolanalytics.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 政策 / 院校订阅表（第 5 组新增）
 *
 * <p>一条记录代表「某用户对某类目标的订阅」：
 * SCHOOL 订阅某所院校、REGION 订阅某地区、POLICY_TYPE 订阅某类政策。</p>
 */
@Data
@TableName("school_subscription")
public class SchoolSubscription {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订阅用户 */
    private Integer userId;

    /** 订阅类型：SCHOOL / REGION / POLICY_TYPE */
    private String subscribeType;

    /** 订阅目标：院校名 / 地区名 / 政策类型 */
    private String targetKey;

    /** 政策类型过滤条件，可为空 */
    private String noticeType;

    /** 是否启用：1 启用、0 取消 */
    private Boolean enabled;

    /** 记录创建时间 */
    private LocalDateTime createTime;

    /** 记录修改时间 */
    private LocalDateTime updateTime;
}
