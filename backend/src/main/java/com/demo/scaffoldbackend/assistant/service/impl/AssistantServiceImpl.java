package com.demo.scaffoldbackend.assistant.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.demo.scaffoldbackend.assistant.ai.AssistantAiResponse;
import com.demo.scaffoldbackend.assistant.ai.AssistantAiService;
import com.demo.scaffoldbackend.assistant.dto.AssistantMessageDTO;
import com.demo.scaffoldbackend.assistant.dto.AssistantPreferenceDTO;
import com.demo.scaffoldbackend.assistant.dto.AssistantSessionDTO;
import com.demo.scaffoldbackend.assistant.entity.AssistantMessage;
import com.demo.scaffoldbackend.assistant.entity.AssistantPreference;
import com.demo.scaffoldbackend.assistant.entity.AssistantSession;
import com.demo.scaffoldbackend.assistant.mapper.AssistantMessageMapper;
import com.demo.scaffoldbackend.assistant.mapper.AssistantPreferenceMapper;
import com.demo.scaffoldbackend.assistant.mapper.AssistantSessionMapper;
import com.demo.scaffoldbackend.assistant.service.AssistantService;
import com.demo.scaffoldbackend.assistant.vo.AssistantMessageVO;
import com.demo.scaffoldbackend.assistant.vo.AssistantPreferenceVO;
import com.demo.scaffoldbackend.assistant.vo.AssistantReplyVO;
import com.demo.scaffoldbackend.assistant.vo.AssistantSessionVO;
import com.demo.scaffoldbackend.assistant.vo.EncouragementVO;
import com.demo.scaffoldbackend.common.exception.BusinessException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AssistantServiceImpl implements AssistantService {

    private final AssistantPreferenceMapper preferenceMapper;
    private final AssistantSessionMapper sessionMapper;
    private final AssistantMessageMapper messageMapper;
    private final AssistantAiService aiService;
    private final AtomicInteger encouragementSequence = new AtomicInteger();

    @Override
    public AssistantPreferenceVO preference(Integer userId) {
        return preferenceVO(getOrCreatePreference(userId));
    }

    @Override
    @Transactional
    public AssistantPreferenceVO updatePreference(Integer userId, AssistantPreferenceDTO dto) {
        if (!isMode(dto.getMode())) {
            throw new BusinessException(400, "不支持的助教模式");
        }
        AssistantPreference preference = getOrCreatePreference(userId);
        preference.setMode(dto.getMode());
        if (dto.getAutoRead() != null) {
            preference.setAutoRead(dto.getAutoRead());
        }
        preference.setUpdatedAt(LocalDateTime.now());
        preferenceMapper.updateById(preference);
        return preferenceVO(preference);
    }

    @Override
    @Transactional
    public AssistantSessionVO createSession(Integer userId, AssistantSessionDTO dto) {
        AssistantSession session = new AssistantSession();
        session.setUserId(userId);
        session.setMode(getOrCreatePreference(userId).getMode());
        session.setTitle(
            dto.getTitle() == null || dto.getTitle().isBlank()
                ? "新的学习问题"
                : dto.getTitle().trim()
        );
        session.setLastMessageAt(LocalDateTime.now());
        session.setCreatedAt(LocalDateTime.now());
        sessionMapper.insert(session);
        return sessionVO(session);
    }

    @Override
    @Transactional
    public AssistantSessionVO renameSession(
        Integer userId,
        Long sessionId,
        AssistantSessionDTO dto
    ) {
        AssistantSession session = requireSession(userId, sessionId);
        String title = dto.getTitle() == null ? "" : dto.getTitle().trim();
        if (title.isEmpty()) {
            throw new BusinessException(400, "会话名称不能为空");
        }
        if (title.length() > 128) {
            throw new BusinessException(400, "会话名称不能超过128个字符");
        }
        session.setTitle(title);
        sessionMapper.updateById(session);
        return sessionVO(session);
    }

    @Override
    public List<AssistantSessionVO> sessions(Integer userId) {
        String mode = getOrCreatePreference(userId).getMode();
        return sessionMapper
            .selectList(
                Wrappers.<AssistantSession>lambdaQuery()
                    .eq(AssistantSession::getUserId, userId)
                    .eq(AssistantSession::getMode, mode)
                    .orderByDesc(AssistantSession::getLastMessageAt)
            )
            .stream()
            .map(this::sessionVO)
            .toList();
    }

    @Override
    @Transactional
    public void deleteSession(Integer userId, Long sessionId) {
        requireSession(userId, sessionId);
        messageMapper.delete(
            Wrappers.<AssistantMessage>lambdaQuery().eq(AssistantMessage::getSessionId, sessionId)
        );
        sessionMapper.deleteById(sessionId);
    }

    @Override
    public List<AssistantMessageVO> messages(Integer userId, Long sessionId) {
        requireSession(userId, sessionId);
        return messageMapper
            .selectList(
                Wrappers.<AssistantMessage>lambdaQuery()
                    .eq(AssistantMessage::getSessionId, sessionId)
                    .orderByAsc(AssistantMessage::getCreatedAt)
                    .orderByAsc(AssistantMessage::getId)
            )
            .stream()
            .map(this::messageVO)
            .toList();
    }

    @Override
    @Transactional
    public AssistantReplyVO send(Integer userId, Long sessionId, AssistantMessageDTO dto) {
        return sendInternal(userId, sessionId, dto, null);
    }

    @Override
    @Transactional
    public AssistantReplyVO sendStream(
        Integer userId,
        Long sessionId,
        AssistantMessageDTO dto,
        Consumer<String> onDelta
    ) {
        return sendInternal(userId, sessionId, dto, onDelta);
    }

    private AssistantReplyVO sendInternal(
        Integer userId,
        Long sessionId,
        AssistantMessageDTO dto,
        Consumer<String> onDelta
    ) {
        AssistantSession session = requireSession(userId, sessionId); // 确认会话属于当前用户
        String content = dto.getContent().trim();
        LocalDateTime now = LocalDateTime.now();
        AssistantMessage user = saveMessage(sessionId, "USER", content, now); // 先保存用户问题
        if (session.getTitle().equals("新的学习问题")) {
            session.setTitle(
                content.length() > 24 ? content.substring(0, 24) + "…" : content
            );
        }
        // 带最近聊天记录调用 AI
        AssistantAiResponse aiResponse =
            onDelta == null
                ? aiService.reply(getOrCreatePreference(userId).getMode(), recentHistory(sessionId))
                : aiService.streamReply(
                      getOrCreatePreference(userId).getMode(),
                      recentHistory(sessionId),
                      onDelta
                  );
        AssistantMessage assistant = saveMessage(
            sessionId,
            "ASSISTANT",
            aiResponse.content(),
            LocalDateTime.now()
        ); // 保存完整回答
        session.setLastMessageAt(LocalDateTime.now());
        sessionMapper.updateById(session);
        AssistantReplyVO reply = new AssistantReplyVO();
        reply.setUserMessage(messageVO(user));
        reply.setAssistantMessage(messageVO(assistant));
        reply.setAiProvider(aiResponse.provider());
        return reply;
    }

    @Override
    @Transactional
    public void deleteMessage(Integer userId, Long sessionId, Long messageId) {
        requireSession(userId, sessionId);
        AssistantMessage message = requireMessage(sessionId, messageId);
        messageMapper.deleteById(message.getId());
    }

    @Override
    public EncouragementVO encouragement(Integer userId) {
        String mode = getOrCreatePreference(userId).getMode();
        List<String> contents = switch (mode) {
            case "GENTLE" -> List.of(
                "今天愿意坐下来学习已经很棒了，慢一点也没关系。",
                "不用要求自己一次做到完美，先完成眼前这一小步。",
                "遇到卡点并不代表你学不会，它只是提醒你需要换个角度。",
                "给自己一点耐心，稳定地前进比偶尔冲刺更可靠。"
            );
            case "STRICT" -> List.of(
                "现在就完成一个最小任务：写下下一步，并专注 25 分钟。",
                "别等状态，先行动十分钟；开始之后再谈难不难。",
                "把目标写成可检查的结果，完成之前不要给自己找借口。",
                "今天的任务今天闭环：做完、检查、复盘，一个都不能少。"
            );
            default -> List.of(
                "把一个知识点讲给自己听，能讲清楚才算真正掌握。",
                "先抓核心概念，再用一道题验证，学习效率会更高。",
                "错题的价值不在答案，而在找出自己思路断开的地方。",
                "完成一轮输入后马上主动回忆，记忆会比重复阅读更牢固。"
            );
        };
        String title = switch (mode) {
            case "GENTLE" -> "温柔提醒";
            case "STRICT" -> "执行清单";
            default -> "学霸策略";
        };
        int index = Math.floorMod(encouragementSequence.getAndIncrement(), contents.size());
        return new EncouragementVO(mode, title, contents.get(index));
    }

    private AssistantPreference getOrCreatePreference(Integer userId) {
        AssistantPreference found = preferenceMapper.selectOne(
            Wrappers.<AssistantPreference>lambdaQuery().eq(AssistantPreference::getUserId, userId)
        );
        if (found != null) {
            return found;
        }
        AssistantPreference created = new AssistantPreference();
        created.setUserId(userId);
        created.setMode("TOP_STUDENT");
        created.setAutoRead(false);
        created.setCreatedAt(LocalDateTime.now());
        created.setUpdatedAt(LocalDateTime.now());
        preferenceMapper.insert(created);
        return created;
    }

    private AssistantSession requireSession(Integer userId, Long id) {
        AssistantSession value = sessionMapper.selectById(id);
        String currentMode = getOrCreatePreference(userId).getMode();
        if (
            value == null ||
            !userId.equals(value.getUserId()) ||
            !currentMode.equals(value.getMode())
        ) {
            throw new BusinessException(404, "当前助教模式下不存在该会话");
        }
        return value;
    }

    private AssistantMessage saveMessage(
        Long sessionId,
        String role,
        String content,
        LocalDateTime time
    ) {
        AssistantMessage value = new AssistantMessage();
        value.setSessionId(sessionId);
        value.setRole(role);
        value.setContent(content);
        value.setCreatedAt(time);
        messageMapper.insert(value);
        return value;
    }

    private AssistantMessage requireMessage(Long sessionId, Long messageId) {
        AssistantMessage message = messageMapper.selectById(messageId);
        if (
            message == null || !sessionId.equals(message.getSessionId())
        ) {
            throw new BusinessException(404, "消息不存在");
        }
        return message;
    }

    private List<AssistantMessage> recentHistory(Long sessionId) {
        // 只取最近 20 条，供 AI 理解上下文
        List<AssistantMessage> values = new ArrayList<>(
            messageMapper.selectList(
                Wrappers.<AssistantMessage>lambdaQuery()
                    .eq(AssistantMessage::getSessionId, sessionId)
                    .orderByDesc(AssistantMessage::getId)
                    .last("LIMIT 20")
            )
        );
        Collections.reverse(values);
        return values;
    }

    private boolean isMode(String value) {
        return "TOP_STUDENT".equals(value) || "GENTLE".equals(value) || "STRICT".equals(value);
    }

    private AssistantPreferenceVO preferenceVO(AssistantPreference v) {
        AssistantPreferenceVO x = new AssistantPreferenceVO();
        x.setMode(v.getMode());
        x.setAutoRead(v.getAutoRead());
        return x;
    }

    private AssistantSessionVO sessionVO(AssistantSession v) {
        AssistantSessionVO x = new AssistantSessionVO();
        x.setId(v.getId());
        x.setMode(v.getMode());
        x.setTitle(v.getTitle());
        x.setLastMessageAt(v.getLastMessageAt());
        x.setCreatedAt(v.getCreatedAt());
        return x;
    }

    private AssistantMessageVO messageVO(AssistantMessage v) {
        AssistantMessageVO x = new AssistantMessageVO();
        x.setId(v.getId());
        x.setSessionId(v.getSessionId());
        x.setRole(v.getRole());
        x.setContent(v.getContent());
        x.setCreatedAt(v.getCreatedAt());
        return x;
    }
}
