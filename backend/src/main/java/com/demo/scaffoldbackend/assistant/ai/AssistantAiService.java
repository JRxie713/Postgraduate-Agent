package com.demo.scaffoldbackend.assistant.ai;
import com.demo.scaffoldbackend.assistant.entity.AssistantMessage;
import java.util.List;
import java.util.function.Consumer;

public interface AssistantAiService {
    AssistantAiResponse reply(String mode, List<AssistantMessage> history);

    default AssistantAiResponse streamReply(String mode, List<AssistantMessage> history,
                                            Consumer<String> onDelta) {
        AssistantAiResponse response = reply(mode, history);
        onDelta.accept(response.content());
        return response;
    }
}
