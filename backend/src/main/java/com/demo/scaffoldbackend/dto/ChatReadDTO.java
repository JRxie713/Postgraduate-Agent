package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 已读上报入参
 */
@Data
public class ChatReadDTO {

    /** WebSocket 上报时使用；REST 接口从路径读取 */
    private Long sessionId;

    /** 客户端当前读到的最后一条消息ID */
    @NotNull(message = "已读消息ID不能为空")
    @Positive(message = "已读消息ID必须为正数")
    private Long lastReadMsgId;
}
