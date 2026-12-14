package com.demo.scaffoldbackend.assistant.service;

import com.demo.scaffoldbackend.assistant.dto.AssistantMessageDTO;
import com.demo.scaffoldbackend.assistant.dto.AssistantPreferenceDTO;
import com.demo.scaffoldbackend.assistant.dto.AssistantSessionDTO;
import com.demo.scaffoldbackend.assistant.vo.AssistantMessageVO;
import com.demo.scaffoldbackend.assistant.vo.AssistantPreferenceVO;
import com.demo.scaffoldbackend.assistant.vo.AssistantReplyVO;
import com.demo.scaffoldbackend.assistant.vo.AssistantSessionVO;
import com.demo.scaffoldbackend.assistant.vo.EncouragementVO;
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
