package com.demo.scaffoldbackend.assistant.vo;

import java.time.LocalDateTime;
import lombok.Data;

@Data
public class AssistantSessionVO {

    private Long id;
    private String mode;
    private String title;
    private LocalDateTime lastMessageAt;
    private LocalDateTime createdAt;
}
