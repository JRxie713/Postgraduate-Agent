package com.demo.scaffoldbackend.service.impl;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.config.ChatProperties;
import com.demo.scaffoldbackend.entity.ChatFile;
import com.demo.scaffoldbackend.mapper.ChatFileMapper;
import com.demo.scaffoldbackend.service.ChatService;
import com.demo.scaffoldbackend.storage.FileStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChatChunkServiceImplTest {
    @TempDir Path root;
    ChatFileMapper mapper;
    ChatService chat;
    FileStorage storage;
    ChatProperties properties;
    ChatChunkServiceImpl service;

    @BeforeEach
    void setup() {
        mapper = mock(ChatFileMapper.class);
        chat = mock(ChatService.class);
        storage = mock(FileStorage.class);
        properties = new ChatProperties();
        properties.getUpload().setChunkDir(root.toString());
        when(chat.isMember(10L, 1)).thenReturn(true);
        service = new ChatChunkServiceImpl(mapper, chat, storage, properties);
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
        service = new ChatChunkServiceImpl(mapper, chat, storage, properties);
        assertEquals(List.of(2), service.check(1, 10L, "sample", 2).getUploadedChunks());
        when(chat.isMember(10L, 2)).thenReturn(true);
        assertTrue(service.check(2, 10L, "sample", 2).getUploadedChunks().isEmpty());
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
        assertEquals(7L, service.merge(1, 10L, "sample", "sample.txt", 2, "text/plain").getId());
        verify(storage).store(any(InputStream.class), eq(11L), eq("text/plain"), anyString());
        assertFalse(Files.exists(root.resolve("10_1_sample")));
    }

    @Test
    void badHashIsRejectedAndCanBeRetransmitted() throws Exception {
        assertFalse(service.saveChunk(1, 10L, "sample", 1,
                new MockMultipartFile("file", new byte[] {1}), "bad"));
        assertTrue(service.check(1, 10L, "sample", 1).getUploadedChunks().isEmpty());
        upload(1, "repaired");
        assertEquals(List.of(1), service.check(1, 10L, "sample", 1).getUploadedChunks());
    }

    @Test
    void missingOrCorruptedChunksCannotBeMerged() throws Exception {
        upload(1, "first");
        assertEquals(409, assertThrows(BusinessException.class,
                () -> service.merge(1, 10L, "sample", "a.txt", 2, "text/plain")).getCode());
        Files.writeString(root.resolve("10_1_sample/00000001.part"), "corrupted");
        assertEquals(409, assertThrows(BusinessException.class,
                () -> service.merge(1, 10L, "sample", "a.txt", 1, "text/plain")).getCode());
        assertTrue(service.check(1, 10L, "sample", 1).getUploadedChunks().isEmpty());
        verifyNoInteractions(storage);
    }

    @Test
    void membershipPathsAndSizeAreChecked() throws Exception {
        assertEquals(403, assertThrows(BusinessException.class,
                () -> service.check(2, 10L, "sample", 1)).getCode());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.check(1, 10L, "../escape", 1)).getCode());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.check(1, 10L, "sample", 10001)).getCode());
        upload(1, "large");
        properties.setFileMaxBytes(2);
        assertEquals(413, assertThrows(BusinessException.class,
                () -> service.merge(1, 10L, "sample", "a.txt", 1, "text/plain")).getCode());
        verifyNoInteractions(storage);
    }
}
