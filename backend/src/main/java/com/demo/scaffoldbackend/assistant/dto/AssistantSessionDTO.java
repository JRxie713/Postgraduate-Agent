package com.demo.scaffoldbackend.assistant.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class AssistantSessionDTO {

    @Size(max = 100, message = "会话标题不能超过 100 个字符")
    private String title;
}
