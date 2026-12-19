package com.demo.scaffoldbackend.security;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 上传文件安全校验。
 *
 * <p>服务端不信任前端传来的 Content-Type 与文件名，依次做四层校验：</p>
 * <ol>
 *   <li>扩展名白名单：只允许图片、常见文档、压缩包与 MP4 视频，拒绝 jsp/exe/sh 等可执行后缀</li>
 *   <li>MIME 与扩展名一致：Content-Type 与后缀不匹配直接拒绝</li>
 *   <li>魔数校验：读取文件头字节，确认真实类型与声明一致，防止改后缀绕过</li>
 *   <li>文件名规范化：去除路径分隔符，配合 UUID 重命名防目录穿越与覆盖</li>
 * </ol>
 */
@Component
public class FileSecurityValidator {

    /** 扩展名 → 期望的 Content-Type 前缀 */
    private static final Map<String, Set<String>> ALLOWED = new LinkedHashMap<>();

    static {
        ALLOWED.put("jpg", Set.of("image/jpeg"));
        ALLOWED.put("jpeg", Set.of("image/jpeg"));
        ALLOWED.put("png", Set.of("image/png"));
        ALLOWED.put("gif", Set.of("image/gif"));
        ALLOWED.put("webp", Set.of("image/webp"));
        ALLOWED.put("bmp", Set.of("image/bmp"));
        ALLOWED.put("pdf", Set.of("application/pdf"));
        ALLOWED.put("txt", Set.of("text/plain"));
        ALLOWED.put("md", Set.of("text/plain", "text/markdown"));
        ALLOWED.put("doc", Set.of("application/msword"));
        ALLOWED.put("docx", Set.of("application/vnd.openxmlformats-officedocument.wordprocessingml.document"));
        ALLOWED.put("xls", Set.of("application/vnd.ms-excel"));
        ALLOWED.put("xlsx", Set.of("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        ALLOWED.put("ppt", Set.of("application/vnd.ms-powerpoint"));
        ALLOWED.put("pptx", Set.of("application/vnd.openxmlformats-officedocument.presentationml.presentation"));
        ALLOWED.put("zip", Set.of("application/zip", "application/x-zip-compressed"));
        ALLOWED.put("mp4", Set.of("video/mp4", "application/mp4"));
    }

    /** 常见类型的魔数（文件头），用于识别改后缀的伪装文件 */
    private static final Map<String, byte[][]> MAGIC = new LinkedHashMap<>();

    static {
        MAGIC.put("jpg", new byte[][]{{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}});
        MAGIC.put("jpeg", new byte[][]{{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}});
        MAGIC.put("png", new byte[][]{{(byte) 0x89, 'P', 'N', 'G'}});
        MAGIC.put("gif", new byte[][]{{'G', 'I', 'F', '8'}});
        MAGIC.put("webp", new byte[][]{{'R', 'I', 'F', 'F'}});
        MAGIC.put("bmp", new byte[][]{{'B', 'M'}});
        MAGIC.put("pdf", new byte[][]{{'%', 'P', 'D', 'F'}});
        MAGIC.put("zip", new byte[][]{{'P', 'K', 0x03, 0x04}});
        MAGIC.put("docx", new byte[][]{{'P', 'K', 0x03, 0x04}});
        MAGIC.put("xlsx", new byte[][]{{'P', 'K', 0x03, 0x04}});
        MAGIC.put("pptx", new byte[][]{{'P', 'K', 0x03, 0x04}});
        MAGIC.put("doc", new byte[][]{{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0}});
        MAGIC.put("xls", new byte[][]{{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0}});
        MAGIC.put("ppt", new byte[][]{{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0}});
    }

    /** 校验并返回规范化后的扩展名（小写、不含点） */
    public String validate(MultipartFile file) {
        String original = file.getOriginalFilename();
        if (original == null || original.isBlank()) {
            throw new BusinessException(400, "文件名不能为空");
        }
        // 防止 Windows 路径与目录穿越：原始文件名里出现 .. 直接拒绝，再剥离目录只看纯文件名
        if (original.contains("..")) {
            throw new BusinessException(400, "文件名非法");
        }
        String name = original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        if (name.contains("..")) {
            throw new BusinessException(400, "文件名非法");
        }
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            throw new BusinessException(400, "文件缺少扩展名");
        }
        String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        Set<String> allowedTypes = ALLOWED.get(ext);
        if (allowedTypes == null) {
            throw new BusinessException(400, "不支持的文件类型：" + ext);
        }
        String contentType = file.getContentType();
        if (contentType != null && !contentType.isBlank()
                && allowedTypes.stream().noneMatch(contentType::startsWith)) {
            throw new BusinessException(400, "文件类型与扩展名不匹配");
        }
        checkMagic(file, ext);
        return ext;
    }

    /** 只校验扩展名与大小（分片合并场景，完整文件在服务端尚未拼好时使用） */
    public void validateExtension(String fileName, long totalSize, long maxBytes) {
        if (fileName == null || fileName.isBlank()) {
            throw new BusinessException(400, "文件名不能为空");
        }
        String name = fileName.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        if (dot < 0) {
            throw new BusinessException(400, "文件缺少扩展名");
        }
        String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!ALLOWED.containsKey(ext)) {
            throw new BusinessException(400, "不支持的文件类型：" + ext);
        }
        if (totalSize > maxBytes) {
            throw new BusinessException(413, "文件超出大小上限");
        }
    }

    /** 读取文件头做魔数校验，不消费调用方的输入流 */
    private void checkMagic(MultipartFile file, String ext) {
        byte[][] signatures = MAGIC.get(ext);
        if (signatures == null) {
            return;
        }
        byte[] head = new byte[8];
        int read;
        try (InputStream in = file.getInputStream()) {
            read = in.read(head);
        } catch (IOException e) {
            throw new BusinessException(400, "读取文件头失败");
        }
        if (read <= 0) {
            throw new BusinessException(400, "文件内容为空");
        }
        for (byte[] signature : signatures) {
            if (read >= signature.length && Arrays.equals(Arrays.copyOf(head, signature.length), signature)) {
                return;
            }
        }
        throw new BusinessException(400, "文件内容与扩展名不符，已拒绝上传");
    }
}
