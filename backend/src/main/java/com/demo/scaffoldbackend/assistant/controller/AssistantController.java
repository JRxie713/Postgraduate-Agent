package com.demo.scaffoldbackend.assistant.controller;

import com.demo.scaffoldbackend.assistant.dto.AssistantMessageDTO;
import com.demo.scaffoldbackend.assistant.dto.AssistantPreferenceDTO;
import com.demo.scaffoldbackend.assistant.dto.AssistantSessionDTO;
import com.demo.scaffoldbackend.assistant.service.AssistantService;
import com.demo.scaffoldbackend.assistant.vo.AssistantMessageVO;
import com.demo.scaffoldbackend.assistant.vo.AssistantPreferenceVO;
import com.demo.scaffoldbackend.assistant.vo.AssistantReplyVO;
import com.demo.scaffoldbackend.assistant.vo.AssistantSessionVO;
import com.demo.scaffoldbackend.assistant.vo.EncouragementVO;
import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.common.result.Result;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/assistant")
@RequiredArgsConstructor
@PreAuthorize("hasRole('STUDENT')")
public class AssistantController {

    private final AssistantService assistantService;

    @GetMapping("/preference")
    public Result<AssistantPreferenceVO> preference(Authentication a) {
        return Result.success(assistantService.preference(userId(a)));
    }

    @PutMapping("/preference")
    public Result<AssistantPreferenceVO> updatePreference(
        Authentication a,
        @Valid @RequestBody AssistantPreferenceDTO dto
    ) {
        return Result.success(assistantService.updatePreference(userId(a), dto));
    }

    @PostMapping("/sessions")
    public Result<AssistantSessionVO> createSession(
        Authentication a,
        @Valid @RequestBody AssistantSessionDTO dto
    ) {
        return Result.success(assistantService.createSession(userId(a), dto));
    }

    @PutMapping("/sessions/{id}")
    public Result<AssistantSessionVO> renameSession(
        Authentication a,
        @PathVariable Long id,
        @Valid @RequestBody AssistantSessionDTO dto
    ) {
        return Result.success(assistantService.renameSession(userId(a), id, dto));
    }

    @GetMapping("/sessions")
    public Result<List<AssistantSessionVO>> sessions(Authentication a) {
        return Result.success(assistantService.sessions(userId(a)));
    }

    @DeleteMapping("/sessions/{id}")
    public Result<Boolean> deleteSession(Authentication a, @PathVariable Long id) {
        assistantService.deleteSession(userId(a), id);
        return Result.success(true);
    }

    @GetMapping("/sessions/{id}/messages")
    public Result<List<AssistantMessageVO>> messages(Authentication a, @PathVariable Long id) {
        return Result.success(assistantService.messages(userId(a), id));
    }

    @PostMapping("/sessions/{id}/messages")
    public Result<AssistantReplyVO> send(
        Authentication a,
        @PathVariable Long id,
        @Valid @RequestBody AssistantMessageDTO dto
    ) {
        return Result.success(assistantService.send(userId(a), id, dto));
    }

    @PostMapping(
        value = "/sessions/{id}/messages/stream",
        produces = MediaType.TEXT_EVENT_STREAM_VALUE
    )
    public SseEmitter stream(
        Authentication a,
        @PathVariable Long id,
        @Valid @RequestBody AssistantMessageDTO dto
    ) {
        Integer currentUserId = userId(a);
        SseEmitter emitter = new SseEmitter(95_000L);
        AtomicBoolean closed = new AtomicBoolean(false);
        emitter.onCompletion(() -> closed.set(true));
        emitter.onTimeout(() -> {
            closed.set(true);
            emitter.complete();
        });
        emitter.onError(error -> closed.set(true));
        CompletableFuture.runAsync(() -> {
            try {
                // 业务层每生成一段文字，就通过 delta 推给前端
                AssistantReplyVO reply = assistantService.sendStream(
                    currentUserId,
                    id,
                    dto,
                    delta -> sendEvent(emitter, closed, "delta", Map.of("content", delta))
                );
                sendEvent(emitter, closed, "done", reply); // 通知前端：回答完成
                emitter.complete();
            } catch (CancellationException ignored) {
                emitter.complete();
            } catch (Exception e) {
                if (!closed.get()) {
                    sendEvent(
                        emitter,
                        closed,
                        "error",
                        Map.of("message", "回答生成失败，请稍后重试")
                    );
                    emitter.complete();
                }
            }
        });
        return emitter;
    }

    @DeleteMapping("/sessions/{sessionId}/messages/{messageId}")
    public Result<Boolean> deleteMessage(
        Authentication a,
        @PathVariable Long sessionId,
        @PathVariable Long messageId
    ) {
        assistantService.deleteMessage(userId(a), sessionId, messageId);
        return Result.success(true);
    }

    @GetMapping("/encouragement")
    public Result<EncouragementVO> encouragement(Authentication a) {
        return Result.success(assistantService.encouragement(userId(a)));
    }

    private Integer userId(Authentication a) {
        try {
            if (a == null) {
                throw new NumberFormatException();
            }
            return Integer.valueOf(a.getName());
        } catch (NumberFormatException e) {
            throw new BusinessException(401, "未登录或令牌已失效");
        }
    }

    private void sendEvent(SseEmitter emitter, AtomicBoolean closed, String name, Object data) {
        if (closed.get()) {
            throw new CancellationException("客户端已断开");
        }
        try {
            emitter.send(SseEmitter.event().name(name).data(data));
        } catch (IOException | IllegalStateException e) {
            closed.set(true);
            throw new CancellationException("客户端已断开");
        }
    }
}
