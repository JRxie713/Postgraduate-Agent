package com.demo.scaffoldbackend.service.impl;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.config.ChatProperties;
import com.demo.scaffoldbackend.dto.ChatChunkCheckDTO;
import com.demo.scaffoldbackend.entity.ChatFile;
import com.demo.scaffoldbackend.mapper.ChatFileMapper;
import com.demo.scaffoldbackend.security.FileSecurityValidator;
import com.demo.scaffoldbackend.service.ChatService;
import com.demo.scaffoldbackend.storage.FileStorage;
import com.demo.scaffoldbackend.vo.ChatChunkCheckVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockMultipartFile;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChatChunkServiceImplTest {
    @TempDir Path root;
    ChatFileMapper mapper;
    ChatService chat;
    FileStorage storage;
    ChatProperties properties;
    StringRedisTemplate redis;
    ChatChunkServiceImpl service;

    @BeforeEach
    void setup() {
        mapper = mock(ChatFileMapper.class);
        chat = mock(ChatService.class);
        storage = mock(FileStorage.class);
        redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
        properties = new ChatProperties();
        properties.getUpload().setChunkDir(root.toString());
        when(chat.isMember(10L, 1)).thenReturn(true);
        service = newService();
    }

    ChatChunkServiceImpl newService() {
        return new ChatChunkServiceImpl(mapper, chat, storage, properties, redis, new FileSecurityValidator());
    }

    ChatChunkCheckDTO checkDTO(String fileId, int totalChunks) {
        ChatChunkCheckDTO dto = new ChatChunkCheckDTO();
        dto.setSessionId(10L);
        dto.setFileId(fileId);
        dto.setFileName("sample.txt");
        dto.setTotalChunks(totalChunks);
        return dto;
    }

    ChatChunkCheckVO check(int userId, String fileId, int totalChunks) {
        return service.check(userId, checkDTO(fileId, totalChunks));
    }

    void upload(int index, String value) throws Exception {
        byte[] bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        assertTrue(service.saveChunk(1, 10L, "sample", index,
                new MockMultipartFile("file", bytes), hash));
    }

    @Test
    void resumeAcrossServiceRestartIsIsolatedByUploader() throws Exception {
        upload(2, "world");
        service = newService();
        assertEquals(List.of(2), check(1, "sample", 2).getUploadedChunks());
        verify(redis.opsForHash(), atLeastOnce()).put(eq("chat:upload:breakpoint:10_1_sample"),
                eq("chunk:2"), anyString());
        verify(redis, atLeastOnce()).expire(eq("chat:upload:breakpoint:10_1_sample"),
                eq(Duration.ofHours(24)));
        when(chat.isMember(10L, 2)).thenReturn(true);
        assertTrue(check(2, "sample", 2).getUploadedChunks().isEmpty());
    }

    @Test
    void redisManifestRestoresMissingLocalHashFile() throws Exception {
        upload(2, "world");
        Path hashFile = root.resolve("10_1_sample/00000002.sha256");
        String hash = Files.readString(hashFile);
        Files.delete(hashFile);
        when(redis.opsForHash().entries("chat:upload:breakpoint:10_1_sample"))
                .thenReturn(Map.of("totalChunks", "2", "chunk:2", hash));

        assertEquals(List.of(2), check(1, "sample", 2).getUploadedChunks());
        assertEquals(hash, Files.readString(hashFile));
    }

    @Test
    void mergePreservesBytesAndCleansChunks() throws Exception {
        upload(2, "world");
        upload(1, "hello ");
        doAnswer(call -> {
            assertEquals("hello world", new String(((InputStream) call.getArgument(0)).readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8));
            return null;
        }).when(storage).store(any(InputStream.class), eq(11L), eq("text/plain"), anyString());
        when(mapper.insert(any(ChatFile.class))).thenAnswer(call -> {
            ((ChatFile) call.getArgument(0)).setId(7L);
            return 1;
        });
        String fileHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest("hello world".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertEquals(7L, service.merge(1, 10L, "sample", "sample.txt", 2, "text/plain", fileHash).getId());
        verify(storage).store(any(InputStream.class), eq(11L), eq("text/plain"), anyString());
        verify(redis.opsForValue()).set("chat:file:sha256:" + fileHash, "7");
        assertFalse(Files.exists(root.resolve("10_1_sample")));
    }

    @Test
    void mp4ChunksCanBeMerged() throws Exception {
        upload(1, "mp4-content");
        when(mapper.insert(any(ChatFile.class))).thenAnswer(call -> {
            ((ChatFile) call.getArgument(0)).setId(9L);
            return 1;
        });
        String fileHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest("mp4-content".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        long size = "mp4-content".getBytes(java.nio.charset.StandardCharsets.UTF_8).length;

        assertEquals(9L, service.merge(1, 10L, "sample", "sample.mp4", 1, "video/mp4", fileHash).getId());
        verify(storage).store(any(InputStream.class), eq(size), eq("video/mp4"), endsWith(".mp4"));
    }

    @Test
    void badHashIsRejectedAndCanBeRetransmitted() throws Exception {
        assertFalse(service.saveChunk(1, 10L, "sample", 1,
                new MockMultipartFile("file", new byte[] {1}), "bad"));
        assertTrue(check(1, "sample", 1).getUploadedChunks().isEmpty());
        upload(1, "repaired");
        assertEquals(List.of(1), check(1, "sample", 1).getUploadedChunks());
    }

    @Test
    void missingOrCorruptedChunksCannotBeMerged() throws Exception {
        upload(1, "first");
        assertEquals(409, assertThrows(BusinessException.class,
                () -> service.merge(1, 10L, "sample", "a.txt", 2, "text/plain", null)).getCode());
        Files.writeString(root.resolve("10_1_sample/00000001.part"), "corrupted");
        assertEquals(409, assertThrows(BusinessException.class,
                () -> service.merge(1, 10L, "sample", "a.txt", 1, "text/plain", null)).getCode());
        assertTrue(check(1, "sample", 1).getUploadedChunks().isEmpty());
        verifyNoInteractions(storage);
    }

    @Test
    void membershipPathsAndSizeAreChecked() throws Exception {
        assertEquals(403, assertThrows(BusinessException.class,
                () -> check(2, "sample", 1)).getCode());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.check(1, checkDTO("../escape", 1))).getCode());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.check(1, checkDTO("sample", 10001))).getCode());
        upload(1, "large");
        properties.setFileMaxBytes(2);
        assertEquals(413, assertThrows(BusinessException.class,
                () -> service.merge(1, 10L, "sample", "a.txt", 1, "text/plain", null)).getCode());
        verifyNoInteractions(storage);
    }

    @Test
    void instantUploadReusesObjectWithSessionScopedFileRecord() {
        String fileHash = "a".repeat(64);
        ChatFile source = new ChatFile();
        source.setId(7L);
        source.setSessionId(99L);
        source.setUploaderId(2);
        source.setFileName("original.txt");
        source.setFileSize(11L);
        source.setContentType("text/plain");
        source.setStorageKey("chat/shared/original.txt");
        source.setFileSha256(fileHash);
        source.setCreateTime(LocalDateTime.now());
        when(mapper.selectOne(any())).thenReturn(source);
        when(mapper.insert(any(ChatFile.class))).thenAnswer(call -> {
            ((ChatFile) call.getArgument(0)).setId(8L);
            return 1;
        });

        ChatChunkCheckDTO dto = checkDTO("sample", 2);
        dto.setFileSha256(fileHash);
        dto.setFileSize(11L);
        dto.setContentType("text/plain");
        ChatChunkCheckVO result = service.check(1, dto);

        assertTrue(result.isInstant());
        assertEquals(8L, result.getFile().getId());
        assertEquals(10L, result.getFile().getSessionId());
        assertEquals("sample.txt", result.getFile().getFileName());
        assertTrue(result.getUploadedChunks().isEmpty());
        verify(mapper).insert(argThat((ChatFile file) -> file.getSessionId().equals(10L)
                && file.getUploaderId().equals(1)
                && file.getStorageKey().equals("chat/shared/original.txt")
                && file.getFileSha256().equals(fileHash)));
        verifyNoInteractions(storage);
    }

    @Test
    void mergedContentMustMatchDeclaredFileHash() throws Exception {
        upload(1, "actual");
        BusinessException error = assertThrows(BusinessException.class,
                () -> service.merge(1, 10L, "sample", "a.txt", 1, "text/plain", "0".repeat(64)));
        assertEquals(409, error.getCode());
        assertFalse(Files.exists(root.resolve("10_1_sample")));
        verifyNoInteractions(storage);
    }
}
