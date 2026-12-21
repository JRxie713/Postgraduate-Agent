package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 创建/打开私聊会话
 */
@Data
public class ChatPrivateSessionDTO {

    @NotNull(message = "聊天对象不能为空")
    @Positive(message = "聊天对象ID必须为正数")
    private Integer peerId;
}
