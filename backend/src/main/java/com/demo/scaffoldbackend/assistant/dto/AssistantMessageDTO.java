package com.demo.scaffoldbackend.assistant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class AssistantMessageDTO {

    @NotBlank(message = "消息不能为空")
    @Size(max = 4000, message = "消息不能超过4000字")
    private String content;
}
