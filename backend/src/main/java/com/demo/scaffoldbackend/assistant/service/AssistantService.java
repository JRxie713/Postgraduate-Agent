package com.demo.scaffoldbackend.assistant.service;

import com.demo.scaffoldbackend.assistant.dto.*;
import com.demo.scaffoldbackend.assistant.vo.*;
import java.util.List;
import java.util.function.Consumer;

public interface AssistantService {
    AssistantPreferenceVO preference(Integer userId);
    AssistantPreferenceVO updatePreference(Integer userId, AssistantPreferenceDTO dto);
    AssistantSessionVO createSession(Integer userId, AssistantSessionDTO dto);
    AssistantSessionVO renameSession(Integer userId, Long sessionId, AssistantSessionDTO dto);
    List<AssistantSessionVO> sessions(Integer userId);
    void deleteSession(Integer userId, Long sessionId);
    List<AssistantMessageVO> messages(Integer userId, Long sessionId);
    AssistantReplyVO send(Integer userId, Long sessionId, AssistantMessageDTO dto);
    AssistantReplyVO sendStream(
        Integer userId,
        Long sessionId,
        AssistantMessageDTO dto,
        Consumer<String> onDelta
    );
    void deleteMessage(Integer userId, Long sessionId, Long messageId);
    EncouragementVO encouragement(Integer userId);
}
