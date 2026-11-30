package com.demo.scaffoldbackend.mock.service;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 主观题图片存储：保存到本机 data/mock-uploads 目录，返回逻辑访问路径。
 */
@Service
public class MockFileService {

    private static final Set<String> ALLOWED_EXT = Set.of("jpg", "jpeg", "png", "webp", "gif", "bmp");

    private final Path root = Paths.get("data", "mock-uploads").toAbsolutePath().normalize();

    /**
     * 保存图片并返回逻辑路径。
     */
    public String store(byte[] data, String originalFilename, String contentType) {
        if (data == null || data.length == 0) {
            throw new BusinessException(400, "上传的图片为空");
        }
        if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
            throw new BusinessException(400, "主观题仅支持上传图片文件");
        }
        String ext = extensionOf(originalFilename, contentType);
        String fileName = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        try {
            Files.createDirectories(root);
            Files.write(root.resolve(fileName), data);
        } catch (IOException e) {
            throw new BusinessException(500, "图片保存失败，请稍后重试");
        }
        return "/mock-uploads/" + fileName;
    }

    private String extensionOf(String filename, String contentType) {
        if (filename != null && filename.contains(".")) {
            String ext = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
            if (ALLOWED_EXT.contains(ext)) {
                return ext;
            }
        }
        return switch (contentType.toLowerCase(Locale.ROOT)) {
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            case "image/gif" -> "gif";
            case "image/bmp" -> "bmp";
            default -> "jpg";
        };
    }
}
