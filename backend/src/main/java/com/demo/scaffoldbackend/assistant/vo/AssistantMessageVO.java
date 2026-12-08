package com.demo.scaffoldbackend.assistant.vo;

import java.time.LocalDateTime;
import lombok.Data;

@Data
public class AssistantMessageVO {

    private Long id;
    private Long sessionId;
    private String role;
    private String content;
    private LocalDateTime createdAt;
}
