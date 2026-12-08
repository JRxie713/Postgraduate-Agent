package com.demo.scaffoldbackend.assistant.vo;

import lombok.Data;

@Data
public class AssistantReplyVO {

    private AssistantMessageVO userMessage;
    private AssistantMessageVO assistantMessage;
    private String aiProvider;
}
