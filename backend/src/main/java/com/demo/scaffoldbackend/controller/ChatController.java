package com.demo.scaffoldbackend.controller;

import com.demo.scaffoldbackend.chat.ChatWsTicketService;
import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.common.result.Result;
import com.demo.scaffoldbackend.config.ChatProperties;
import com.demo.scaffoldbackend.dto.ChatAddMembersDTO;
import com.demo.scaffoldbackend.dto.ChatChunkCheckDTO;
import com.demo.scaffoldbackend.dto.ChatGroupSessionDTO;
import com.demo.scaffoldbackend.dto.ChatPrivateSessionDTO;
import com.demo.scaffoldbackend.dto.ChatReadDTO;
import com.demo.scaffoldbackend.service.ChatChunkService;
import com.demo.scaffoldbackend.service.ChatFileService;
import com.demo.scaffoldbackend.service.ChatService;
import com.demo.scaffoldbackend.vo.ChatChunkCheckVO;
import com.demo.scaffoldbackend.vo.ChatContactVO;
import com.demo.scaffoldbackend.vo.ChatFileUrlVO;
import com.demo.scaffoldbackend.vo.ChatFileVO;
import com.demo.scaffoldbackend.vo.ChatMemberVO;
import com.demo.scaffoldbackend.vo.ChatMessageVO;
import com.demo.scaffoldbackend.vo.ChatReadVO;
import com.demo.scaffoldbackend.vo.ChatSessionVO;
import com.demo.scaffoldbackend.vo.ChatWsTicketVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 实时聊天 REST 接口：会话、历史消息、已读、撤回、附件与 WebSocket 票据
 */
@RestController
@RequestMapping("/api/chat")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('chat:view')")
public class ChatController {

    private final ChatService chatService;
    private final ChatFileService chatFileService;
    private final ChatChunkService chatChunkService;
    private final ChatWsTicketService ticketService;
    private final ChatProperties properties;

    // ============================== 连接票据 ==============================

    /** 签发一次性 WebSocket 连接票据 */
    @PostMapping("/ws-ticket")
    public Result<ChatWsTicketVO> wsTicket(Authentication authentication) {
        ChatWsTicketVO vo = new ChatWsTicketVO();
        vo.setTicket(ticketService.issue(currentUserId(authentication)));
        vo.setExpiresIn(properties.getTicketTtlSeconds());
        vo.setWsPath("/ws");
        return Result.success(vo);
    }

    // ============================== 会话 ==============================

    @GetMapping("/sessions")
    public Result<List<ChatSessionVO>> sessions(Authentication authentication) {
        return Result.success(chatService.listSessions(currentUserId(authentication)));
    }

    @PostMapping("/sessions/private")
    public Result<ChatSessionVO> privateSession(Authentication authentication,
                                                @Valid @RequestBody ChatPrivateSessionDTO dto) {
        return Result.success(chatService.createPrivateSession(currentUserId(authentication), dto.getPeerId()));
    }

    @PreAuthorize("hasAuthority('chat:manage')")
    @PostMapping("/sessions/group")
    public Result<ChatSessionVO> groupSession(Authentication authentication,
                                              @Valid @RequestBody ChatGroupSessionDTO dto) {
        return Result.success(chatService.createGroupSession(currentUserId(authentication), dto));
    }

    @GetMapping("/sessions/{sessionId}")
    public Result<ChatSessionVO> session(Authentication authentication, @PathVariable Long sessionId) {
        return Result.success(chatService.getSession(currentUserId(authentication), sessionId));
    }

    @GetMapping("/sessions/{sessionId}/members")
    public Result<List<ChatMemberVO>> members(Authentication authentication, @PathVariable Long sessionId) {
        return Result.success(chatService.listMembers(currentUserId(authentication), sessionId));
    }

    @PreAuthorize("hasAuthority('chat:manage')")
    @PostMapping("/sessions/{sessionId}/members")
    public Result<Boolean> addMembers(Authentication authentication, @PathVariable Long sessionId,
                                      @Valid @RequestBody ChatAddMembersDTO dto) {
        chatService.addMembers(currentUserId(authentication), sessionId, dto.getMemberIds());
        return Result.success(true);
    }

    // ============================== 消息 ==============================

    @GetMapping("/sessions/{sessionId}/messages")
    public Result<List<ChatMessageVO>> messages(Authentication authentication, @PathVariable Long sessionId,
                                                @RequestParam(required = false) Long afterId,
                                                @RequestParam(required = false) Long beforeId,
                                                @RequestParam(required = false, defaultValue = "30") Integer size) {
        return Result.success(chatService.history(currentUserId(authentication), sessionId, afterId, beforeId, size));
    }

    @PostMapping("/sessions/{sessionId}/read")
    public Result<ChatReadVO> read(Authentication authentication, @PathVariable Long sessionId,
                                   @Valid @RequestBody ChatReadDTO dto) {
        return Result.success(chatService.markRead(currentUserId(authentication), sessionId, dto.getLastReadMsgId()));
    }

    @PostMapping("/messages/{messageId}/recall")
    public Result<ChatMessageVO> recall(Authentication authentication, @PathVariable Long messageId) {
        return Result.success(chatService.recall(currentUserId(authentication), messageId));
    }

    // ============================== 联系人 ==============================

    @GetMapping("/contacts")
    public Result<List<ChatContactVO>> contacts(Authentication authentication) {
        return Result.success(chatService.contacts(currentUserId(authentication)));
    }

    // ============================== 附件 ==============================

    @PreAuthorize("hasAuthority('chat:manage')")
    @PostMapping("/files")
    public Result<ChatFileVO> upload(Authentication authentication, @RequestParam Long sessionId,
                                     @RequestParam("file") MultipartFile file) {
        return Result.success(chatFileService.upload(currentUserId(authentication), sessionId, file));
    }

    @GetMapping("/files/{fileId}/url")
    public Result<ChatFileUrlVO> fileUrl(Authentication authentication, @PathVariable Long fileId) {
        return Result.success(chatFileService.url(currentUserId(authentication), fileId));
    }

    /**
     * 分片上传第一步：问服务端「哪些片已经有了」，前端跳过这些片即实现断点续传
     */
    @PreAuthorize("hasAuthority('chat:manage')")
    @PostMapping("/files/chunk/check")
    public Result<ChatChunkCheckVO> chunkCheck(Authentication authentication,
                                               @Valid @RequestBody ChatChunkCheckDTO dto) {
        return Result.success(chatChunkService.check(currentUserId(authentication), dto));
    }

    /**
     * 分片上传第二步：上传单个分片
     *
     * 服务端会重算 SHA-256 与前端传来的比对：对得上收下，对不上返回 409 并删除坏片，前端重传该片
     */
    @PreAuthorize("hasAuthority('chat:manage')")
    @PostMapping("/files/chunk/upload")
    public Result<Integer> chunkUpload(Authentication authentication,
                                       @RequestParam Long sessionId,
                                       @RequestParam String fileId,
                                       @RequestParam Integer chunkIndex,
                                       @RequestParam(required = false) String chunkSha256,
                                       @RequestParam("file") MultipartFile file) {
        boolean verified = chatChunkService.saveChunk(currentUserId(authentication),
                sessionId, fileId, chunkIndex, file, chunkSha256);
        if (!verified) {
            return Result.error(409, "第 " + chunkIndex + " 片校验失败，请重传");
        }
        return Result.success(chunkIndex);
    }

    /**
     * 分片上传第三步：合并分片并落库，返回附件元数据（前端随后用 fileId 发消息）
     */
    @PreAuthorize("hasAuthority('chat:manage')")
    @PostMapping("/files/chunk/merge")
    public Result<ChatFileVO> chunkMerge(Authentication authentication,
                                         @RequestParam Long sessionId,
                                         @RequestParam String fileId,
                                         @RequestParam String fileName,
                                         @RequestParam Integer totalChunks,
                                         @RequestParam(required = false) String contentType,
                                         @RequestParam(required = false) String fileSha256) {
        return Result.success(chatChunkService.merge(currentUserId(authentication),
                sessionId, fileId, fileName, totalChunks, contentType, fileSha256));
    }

    /**
     * 本机存储模式下的临时下载入口：凭 JWT 签名令牌访问，不依赖 Authorization 头。
     * OSS 模式不会生成该地址。
     */
    @GetMapping("/files/raw")
    @PreAuthorize("permitAll()")
    public ResponseEntity<Resource> raw(@RequestParam String token,
                                        @RequestParam(required = false) String name,
                                        @RequestParam(required = false, defaultValue = "0") int inline) {
        Path path = chatFileService.localFile(token);
        String detected;
        try {
            detected = Files.probeContentType(path);
        } catch (Exception e) {
            detected = null;
        }
        MediaType mediaType = detected == null
                ? MediaType.APPLICATION_OCTET_STREAM
                : MediaType.parseMediaType(detected);
        Path rawFileName = path.getFileName();
        String defaultFileName = rawFileName == null ? "download" : rawFileName.toString();
        String fileName = name == null || name.isBlank() ? defaultFileName : name;
        ContentDisposition disposition = ContentDisposition
                .builder(inline == 1 ? "inline" : "attachment")
                .filename(fileName, StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(new FileSystemResource(path));
    }

    private Integer currentUserId(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            throw new BusinessException(401, "未登录或令牌已失效");
        }
        try {
            return Integer.valueOf(authentication.getName());
        } catch (NumberFormatException e) {
            throw new BusinessException(401, "非法用户身份");
        }
    }
}
