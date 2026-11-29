package com.demo.scaffoldbackend.assistant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("assistant_message")
public class AssistantMessage {
    @TableId(type = IdType.AUTO) private Long id;
    @TableField("session_id") private Long sessionId;
    private String role;
    private String content;
    @TableField("created_at") private LocalDateTime createdAt;
}
