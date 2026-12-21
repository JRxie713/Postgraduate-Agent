package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 陪学对话请求体
 */
@Data
public class MentorChatDTO {

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 会话ID */
    @Size(max = 64, message = "会话ID不能超过 64 个字符")
    private String sessionId;

    /** 用户消息 */
    @NotBlank(message = "消息内容不能为空")
    @Size(max = 5000, message = "消息内容不能超过 5000 个字符")
    private String message;

    /** 情绪标签 */
    @Size(max = 50, message = "情绪标签不能超过 50 个字符")
    private String emotionTag;
}
