package com.demo.scaffoldbackend.service.impl;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.config.ChatProperties;
import com.demo.scaffoldbackend.entity.ChatFile;
import com.demo.scaffoldbackend.mapper.ChatFileMapper;
import com.demo.scaffoldbackend.service.ChatChunkService;
import com.demo.scaffoldbackend.service.ChatService;
import com.demo.scaffoldbackend.storage.FileStorage;
import com.demo.scaffoldbackend.vo.ChatChunkCheckVO;
import com.demo.scaffoldbackend.vo.ChatFileVO;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 聊天附件分片上传：分片先落本地临时目录，合并后统一写入 chat.storage（本机磁盘或 OSS）
 *
 * <p>磁盘上的样子（chat.upload.chunk-dir = ./data/chat-chunks）：</p>
 * <pre>
 *   ./data/chat-chunks/{sessionId}_{userId}_{fileId}/00000001.part   ← 未合并的分片
 *   ./data/chat-chunks/{sessionId}_{userId}_{fileId}/00000001.sha256 ← 分片落盘时算出的哈希，合并前再比一次
 * </pre>
 *
 * <p>目录名带上会话与上传者：不同人发同一个文件、或同一个人在不同会话发同一个文件，
 * 各走各的分片目录，互不影响；同一会话同一个人发同一个文件则命中续传。</p>
 */
@Service
@RequiredArgsConstructor
public class ChatChunkServiceImpl implements ChatChunkService {

    private static final Logger log = LoggerFactory.getLogger(ChatChunkServiceImpl.class);

    private static final DateTimeFormatter MONTH_FORMAT = DateTimeFormatter.ofPattern("yyyyMM");

    /** fileId 会被拼进目录名，只允许字母数字和 _ -，防止 ../ 之类的路径穿越 */
    private static final Pattern FILE_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");

    private static final String PART_SUFFIX = ".part";
    private static final String HASH_SUFFIX = ".sha256";
    private static final String MERGED_FILE = "merged.tmp";

    /** 合并锁池：固定 64 把按 fileId 散列，避免 map + remove 的竞态 */
    private static final int MERGE_LOCK_COUNT = 64;

    private final Object[] mergeLocks = createMergeLocks();

    private final ChatFileMapper fileMapper;
    private final ChatService chatService;
    private final FileStorage storage;
    private final ChatProperties properties;
    private final com.demo.scaffoldbackend.security.FileSecurityValidator fileSecurityValidator;

    // ==================== 对外三个方法 ====================

    @Override
    public ChatChunkCheckVO check(Integer userId, Long sessionId, String fileId, Integer totalChunks) {
        requireMember(sessionId, userId);
        String id = checkFileId(fileId);
        checkTotalChunks(totalChunks);

        Path dir = chunkDir(sessionId, userId, id);
        List<Integer> uploaded = new ArrayList<>();
        Map<Integer, String> hashes = new LinkedHashMap<>();

        if (Files.isDirectory(dir)) {
            try (Stream<Path> files = Files.list(dir)) {
                files.forEach(p -> {
                    String name = p.getFileName().toString();
                    if (!name.endsWith(PART_SUFFIX)) {
                        return;
                    }
                    int index;
                    try {
                        index = Integer.parseInt(name.substring(0, name.length() - PART_SUFFIX.length()));
                    } catch (NumberFormatException ignore) {
                        return;
                    }
                    uploaded.add(index);
                    Path hashFile = dir.resolve(hashName(index));
                    if (Files.exists(hashFile)) {
                        try {
                            hashes.put(index, Files.readString(hashFile, StandardCharsets.UTF_8).trim());
                        } catch (IOException e) {
                            // 哈希读不出来就当这片不可信，前端会重传
                            log.warn("读取聊天分片哈希失败：{}", hashFile);
                        }
                    }
                });
            } catch (IOException e) {
                throw new BusinessException(500, "读取分片目录失败");
            }
        }

        Collections.sort(uploaded);
        log.info("聊天分片检查：fileId={}, 已收到 {}/{} 片", id, uploaded.size(), totalChunks);

        ChatChunkCheckVO vo = new ChatChunkCheckVO();
        vo.setFileId(id);
        vo.setTotalChunks(totalChunks);
        vo.setUploadedChunks(uploaded);
        vo.setChunkHashes(hashes);
        return vo;
    }

    @Override
    public boolean saveChunk(Integer userId, Long sessionId, String fileId, Integer chunkIndex,
                             MultipartFile chunk, String chunkSha256) {
        requireMember(sessionId, userId);
        String id = checkFileId(fileId);
        if (chunkIndex == null || chunkIndex < 1) {
            throw new BusinessException(400, "分片序号必须从 1 开始");
        }
        if (chunkIndex > properties.getUpload().getMaxChunks()) {
            throw new BusinessException(400, "分片序号不能超过 " + properties.getUpload().getMaxChunks());
        }
        if (chunk == null || chunk.isEmpty()) {
            throw new BusinessException(400, "分片内容为空");
        }

        Path dir = chunkDir(sessionId, userId, id);
        try {
            Files.createDirectories(dir);

            Path part = dir.resolve(partName(chunkIndex));
            // 重复上传同一片直接覆盖，前端重试逻辑无需特殊处理
            try (InputStream in = chunk.getInputStream()) {
                Files.copy(in, part, StandardCopyOption.REPLACE_EXISTING);
            }

            String actual = sha256(part);
            if (chunkSha256 != null && !chunkSha256.isBlank()
                    && !actual.equalsIgnoreCase(chunkSha256.trim())) {
                // 坏片必须删掉，否则合并时会被拼进成品，产生「看起来正常、实际已损坏」的文件
                Files.deleteIfExists(part);
                log.warn("聊天分片校验失败：fileId={}, 第 {} 片，前端 {} / 实际 {}",
                        id, chunkIndex, chunkSha256, actual);
                return false;
            }

            // 记下真实哈希，合并前再校验一次（挡「落盘后放坏/被改」的情况）
            Files.writeString(dir.resolve(hashName(chunkIndex)), actual, StandardCharsets.UTF_8);
            log.info("收到聊天分片：fileId={}, 第 {} 片, {} 字节", id, chunkIndex, chunk.getSize());
            return true;
        } catch (IOException e) {
            throw new BusinessException(500, "保存分片失败，请重试");
        }
    }

    @Override
    @Transactional
    public ChatFileVO merge(Integer userId, Long sessionId, String fileId, String fileName,
                            Integer totalChunks, String contentType) {
        requireMember(sessionId, userId);
        String id = checkFileId(fileId);
        checkTotalChunks(totalChunks);

        Object lock = mergeLocks[Math.floorMod(id.hashCode(), MERGE_LOCK_COUNT)];
        synchronized (lock) {
            Path dir = chunkDir(sessionId, userId, id);
            String mergedName = safeFileName(fileName);
            String type = safeContentType(contentType);
            long limit = type.startsWith("image/")
                    ? properties.getImageMaxBytes()
                    : properties.getFileMaxBytes();

            // 1. 先确认一片都不少，少一片就拒绝合并
            List<Integer> missing = new ArrayList<>();
            for (int i = 1; i <= totalChunks; i++) {
                if (!Files.exists(dir.resolve(partName(i)))) {
                    missing.add(i);
                }
            }
            if (!missing.isEmpty()) {
                throw new BusinessException(409, "缺少第 " + missing + " 片，请重新上传");
            }

            // 2. 每片重算哈希与上传时记录比对，坏片当场删除，前端只补传这几片
            List<Integer> corrupt = new ArrayList<>();
            for (int i = 1; i <= totalChunks; i++) {
                Path part = dir.resolve(partName(i));
                Path hashFile = dir.resolve(hashName(i));
                if (!Files.exists(hashFile)) {
                    corrupt.add(i);
                    continue;
                }
                try {
                    String expected = Files.readString(hashFile, StandardCharsets.UTF_8).trim();
                    if (!sha256(part).equalsIgnoreCase(expected)) {
                        corrupt.add(i);
                    }
                } catch (IOException e) {
                    corrupt.add(i);
                }
            }
            if (!corrupt.isEmpty()) {
                for (Integer i : corrupt) {
                    deleteQuietly(dir.resolve(partName(i)));
                    deleteQuietly(dir.resolve(hashName(i)));
                }
                throw new BusinessException(409, "分片校验失败，需重传第 " + corrupt + " 片");
            }

            // 3. 体积上限：合并前先算总大小，防止靠多片绕过单请求限制把存储写满
            long totalBytes = 0;
            try {
                for (int i = 1; i <= totalChunks; i++) {
                    totalBytes += Files.size(dir.resolve(partName(i)));
                }
            } catch (IOException e) {
                throw new BusinessException(500, "读取分片大小失败");
            }
            if (totalBytes > limit) {
                throw new BusinessException(413, type.startsWith("image/")
                        ? "图片不能超过 10MB" : "文件不能超过 100MB");
            }
            // 分片合并拿不到 MultipartFile，这里仍按扩展名白名单 + 总体积再校验一次，防止改后缀上传可执行文件
            fileSecurityValidator.validateExtension(mergedName, totalBytes, limit);

            // 4. 按序号首尾相接合并成临时文件（FileChannel.transferTo 零拷贝，不占 Java 堆）
            Path merged = dir.resolve(MERGED_FILE);
            try (FileChannel out = FileChannel.open(merged,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING)) {
                for (int i = 1; i <= totalChunks; i++) {
                    try (FileChannel in = FileChannel.open(dir.resolve(partName(i)), StandardOpenOption.READ)) {
                        long size = in.size();
                        long position = 0;
                        while (position < size) {
                            position += in.transferTo(position, size - position, out);
                        }
                    }
                }
            } catch (IOException e) {
                throw new BusinessException(500, "合并分片失败，请重试");
            }

            // 5. 写入附件存储（本机磁盘 / OSS），key 规则与整文件上传保持一致
            String key = "chat/" + sessionId + "/" + LocalDateTime.now().format(MONTH_FORMAT)
                    + "/" + UUID.randomUUID().toString().replace("-", "") + extension(mergedName);
            try (InputStream in = Files.newInputStream(merged)) {
                storage.store(in, totalBytes, type, key);
            } catch (IOException | RuntimeException e) {
                log.error("写入附件存储失败：{}", key, e);
                deleteQuietly(merged);
                throw new BusinessException(500, "写入附件存储失败，请重试");
            }

            // 6. 落库并清理分片目录
            ChatFile entity = new ChatFile();
            entity.setSessionId(sessionId);
            entity.setUploaderId(userId);
            entity.setFileName(mergedName);
            entity.setFileSize(totalBytes);
            entity.setContentType(type);
            entity.setStorageKey(key);
            entity.setCreateTime(LocalDateTime.now());
            fileMapper.insert(entity);

            deleteDirectory(dir);
            log.info("聊天分片合并完成：fileId={} -> {}（{} 片 / {} 字节）", id, key, totalChunks, totalBytes);

            ChatFileVO vo = new ChatFileVO();
            vo.setId(entity.getId());
            vo.setSessionId(sessionId);
            vo.setFileName(mergedName);
            vo.setFileSize(totalBytes);
            vo.setContentType(type);
            vo.setCreateTime(entity.getCreateTime());
            return vo;
        }
    }

    // ==================== 过期分片清理 ====================

    /** 定期清理「传了一半就没人管」的分片；仍在续传的任务每传一片都会刷新 mtime，不会被误删 */
    @Scheduled(fixedDelayString = "${chat.upload.chunk-clean-interval-ms:3600000}",
            initialDelayString = "${chat.upload.chunk-clean-initial-delay-ms:600000}")
    public void cleanExpiredChunks() {
        Path root = chunkRoot();
        if (!Files.isDirectory(root)) {
            return;
        }
        long deadline = System.currentTimeMillis()
                - TimeUnit.HOURS.toMillis(Math.max(1, properties.getUpload().getChunkTtlHours()));
        int removed = 0;
        try (Stream<Path> dirs = Files.list(root)) {
            for (Path dir : dirs.filter(Files::isDirectory).toList()) {
                try {
                    long newest = newestModified(dir);
                    if (newest > 0 && newest < deadline) {
                        deleteDirectory(dir);
                        removed++;
                    }
                } catch (IOException e) {
                    log.warn("清理聊天分片目录失败：{}", dir, e);
                }
            }
        } catch (IOException e) {
            log.warn("扫描聊天分片目录失败：{}", root, e);
        }
        if (removed > 0) {
            log.info("聊天分片清理完成：删除 {} 个超过 {} 小时未更新的上传任务",
                    removed, properties.getUpload().getChunkTtlHours());
        }
    }

    // ==================== 内部小工具 ====================

    private void requireMember(Long sessionId, Integer userId) {
        if (sessionId == null) {
            throw new BusinessException(400, "会话ID不能为空");
        }
        if (!chatService.isMember(sessionId, userId)) {
            throw new BusinessException(403, "你不在该会话中");
        }
    }

    /**
     * 分片目录：{chunkDir}/{sessionId}_{userId}_{fileId}
     *
     * 会话与上传者都是服务端数字 ID，fileId 已按白名单校验过，
     * 目录名不会出现分隔符，不存在路径穿越。
     */
    private Path chunkDir(Long sessionId, Integer userId, String fileId) {
        return chunkRoot().resolve(sessionId + "_" + userId + "_" + fileId);
    }

    private String checkFileId(String fileId) {
        if (fileId == null || !FILE_ID_PATTERN.matcher(fileId).matches()) {
            throw new BusinessException(400, "fileId 不合法");
        }
        return fileId;
    }

    private void checkTotalChunks(Integer totalChunks) {
        if (totalChunks == null || totalChunks < 1) {
            throw new BusinessException(400, "分片总数必须大于 0");
        }
        if (totalChunks > properties.getUpload().getMaxChunks()) {
            throw new BusinessException(400, "分片总数不能超过 " + properties.getUpload().getMaxChunks());
        }
    }

    private Path chunkRoot() {
        return Paths.get(properties.getUpload().getChunkDir()).toAbsolutePath().normalize();
    }

    /** 序号补零到 8 位，保证按文件名排序就是拼接顺序 */
    private String partName(int chunkIndex) {
        return String.format("%08d%s", chunkIndex, PART_SUFFIX);
    }

    private String hashName(int chunkIndex) {
        return String.format("%08d%s", chunkIndex, HASH_SUFFIX);
    }

    /** 算文件 SHA-256，返回 64 位小写十六进制 */
    private String sha256(Path file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new IllegalStateException("当前 JDK 不支持 SHA-256", e);
        }
        byte[] buffer = new byte[8192];
        try (InputStream in = Files.newInputStream(file)) {
            int n;
            while ((n = in.read(buffer)) > 0) {
                digest.update(buffer, 0, n);
            }
        }
        byte[] bytes = digest.digest();
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private long newestModified(Path dir) throws IOException {
        long newest = 0;
        try (Stream<Path> files = Files.list(dir)) {
            for (Path p : files.toList()) {
                newest = Math.max(newest, Files.getLastModifiedTime(p).toMillis());
            }
        }
        return newest;
    }

    private void deleteDirectory(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            // 先删文件后删目录，所以按层级倒序
            List<Path> paths = walk.sorted((a, b) -> b.getNameCount() - a.getNameCount()).toList();
            for (Path p : paths) {
                Files.deleteIfExists(p);
            }
        } catch (IOException e) {
            log.warn("删除聊天分片目录失败：{}", dir, e);
        }
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("删除分片文件失败：{}", path, e);
        }
    }

    private String safeFileName(String original) {
        String name = original == null ? "" : original.trim();
        if (name.isEmpty()) {
            return "file";
        }
        try {
            name = Paths.get(name).getFileName().toString();
        } catch (InvalidPathException e) {
            name = name.replaceAll("[\\\\/]", "_");
        }
        name = name.replaceAll("[\\r\\n\\t]", "").trim();
        if (name.isEmpty()) {
            return "file";
        }
        return name.length() > 120 ? name.substring(name.length() - 120) : name;
    }

    private String safeContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return "application/octet-stream";
        }
        String type = contentType.trim();
        return type.length() > 120 ? "application/octet-stream" : type;
    }

    private String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "";
        }
        String ext = fileName.substring(dot + 1).toLowerCase().replaceAll("[^a-z0-9]", "");
        return ext.isEmpty() || ext.length() > 10 ? "" : "." + ext;
    }

    private static Object[] createMergeLocks() {
        Object[] locks = new Object[MERGE_LOCK_COUNT];
        for (int i = 0; i < MERGE_LOCK_COUNT; i++) {
            locks[i] = new Object();
        }
        return locks;
    }
}
