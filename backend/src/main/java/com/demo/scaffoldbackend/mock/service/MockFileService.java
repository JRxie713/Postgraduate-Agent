package com.demo.scaffoldbackend.mock.service;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.security.FileSecurityValidator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Set;
import java.util.UUID;

/**
 * 主观题图片存储：保存到本机 mock.storage.local-dir（默认 data/mock-uploads），返回逻辑访问路径。
 */
@Service
public class MockFileService {

    private static final Set<String> ALLOWED_EXT = Set.of("jpg", "jpeg", "png", "webp", "gif", "bmp");

    private static final long MAX_IMAGE_BYTES = 20L * 1024 * 1024;

    private final Path root;
    private final FileSecurityValidator fileSecurityValidator;

    public MockFileService(FileSecurityValidator fileSecurityValidator,
                           @Value("${mock.storage.local-dir:./data/mock-uploads}") String localDir) {
        this.fileSecurityValidator = fileSecurityValidator;
        this.root = Paths.get(localDir).toAbsolutePath().normalize();
    }

    /**
     * 保存图片并返回逻辑路径。
     */
    public String store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(400, "上传的图片为空");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new BusinessException(400, "图片不能超过20MB");
        }
        String ext = fileSecurityValidator.validate(file);
        if (!ALLOWED_EXT.contains(ext)) {
            throw new BusinessException(400, "仅支持 jpg、png、gif、webp、bmp 图片");
        }
        String fileName = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        try {
            Files.createDirectories(root);
            Files.write(root.resolve(fileName), file.getBytes());
        } catch (IOException e) {
            throw new BusinessException(500, "图片保存失败，请稍后重试");
        }
        return "/mock-uploads/" + fileName;
    }
}
