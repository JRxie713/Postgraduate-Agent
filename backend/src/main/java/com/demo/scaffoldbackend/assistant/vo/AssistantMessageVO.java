package com.demo.scaffoldbackend.assistant.vo;
import lombok.Data;
import java.time.LocalDateTime;
@Data public class AssistantMessageVO { private Long id; private Long sessionId; private String role; private String content; private LocalDateTime createdAt; }
