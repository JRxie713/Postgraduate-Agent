package com.demo.scaffoldbackend.assistant.vo;
import lombok.Data;
import java.time.LocalDateTime;
@Data public class AssistantSessionVO { private Long id; private String mode; private String title; private LocalDateTime lastMessageAt; private LocalDateTime createdAt; }
