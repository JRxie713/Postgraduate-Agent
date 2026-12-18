package com.demo.scaffoldbackend.controller;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.common.result.Result;
import com.demo.scaffoldbackend.dto.SecurityDemoDTO;
import com.demo.scaffoldbackend.security.AesGcmCipher;
import com.demo.scaffoldbackend.security.DecryptBody;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 配置密文工具接口（仅管理员）。
 *
 * <p>用于演示 yml 敏感配置加密流程：调用加密接口拿到 {@code ENC(...)} 密文，
 * 粘贴到 yml 或 .env 中即可，应用启动时由 EnvironmentPostProcessor 自动解密。</p>
 */
@RestController
@RequestMapping("/api/admin/security/crypto")
@PreAuthorize("hasRole('ADMIN')")
public class AdminSecurityController {

    private final AesGcmCipher cipher;

    public AdminSecurityController(AesGcmCipher cipher) {
        this.cipher = cipher;
    }

    /** 加密一段明文，返回可直接写入配置文件的 ENC(...) 密文 */
    @PostMapping("/encrypt")
    public Result<String> encrypt(@RequestParam String text) {
        requireReady();
        if (text == null || text.isBlank()) {
            throw new BusinessException(400, "待加密内容不能为空");
        }
        return Result.success(cipher.encrypt(text));
    }

    /** 校验密文可解密，返回脱敏预览（不返回完整明文，避免接口成为泄露入口） */
    @GetMapping("/verify")
    public Result<Map<String, Object>> verify(@RequestParam String cipherText) {
        requireReady();
        String plain = cipher.decrypt(cipherText);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("decryptable", true);
        data.put("length", plain.length());
        data.put("preview", plain.length() <= 4 ? "****"
                : plain.substring(0, 2) + "****" + plain.substring(plain.length() - 2));
        return Result.success(data);
    }

    /** 加密算法与状态说明，供答辩演示 */
    @GetMapping("/info")
    public Result<Map<String, Object>> info() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("algorithm", "AES-256-GCM");
        data.put("keySource", "环境变量 SECURITY_CONFIG_KEY（SHA-256 派生）");
        data.put("keyLoaded", cipher.isReady());
        data.put("configSyntax", "ENC(Base64(iv+密文))");
        return Result.success(data);
    }

    /**
     * 密文请求体演示：body 直接提交 {@code ENC(...)}（Content-Type 任意），
     * 服务端解密成 JSON 后执行 @Valid 参数校验，再把校验通过的内容回显。
     */
    @PostMapping("/demo")
    public Result<Map<String, Object>> decryptDemo(@DecryptBody @Valid @RequestBody SecurityDemoDTO dto) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("decrypted", true);
        data.put("message", dto.getMessage());
        data.put("note", "请求体已解密并通过 @Valid 校验");
        return Result.success(data);
    }

    private void requireReady() {
        if (!cipher.isReady()) {
            throw new BusinessException(503, "未配置 SECURITY_CONFIG_KEY，无法加解密配置");
        }
    }
}
