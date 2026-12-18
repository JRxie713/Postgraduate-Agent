package com.demo.scaffoldbackend.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 配置密文加解密（AES-256-GCM）。
 *
 * <p>yml / properties 中的敏感值可以写成 {@code ENC(密文)}，应用启动时由
 * {@link EncryptingEnvironmentPostProcessor} 自动解密替换，源码与配置文件中不再出现明文。
 * 主密钥不落配置，来自环境变量 {@code SECURITY_CONFIG_KEY}。</p>
 */
@Component
public class AesGcmCipher {

    private static final Logger log = LoggerFactory.getLogger(AesGcmCipher.class);

    /** 配置项前缀，只有以此开头的值才会被解密 */
    public static final String PREFIX = "ENC(";
    public static final String SUFFIX = ")";

    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private final byte[] key;
    private final boolean ready;

    public AesGcmCipher(@Value("${security.config-crypto.key:}") String masterKey) {
        this.key = derive(masterKey);
        this.ready = key != null;
        // 字段加密 TypeHandler 不受容器管理，这里把同一个主密钥交给它，
        // 让写在 backend/.env 里的密钥也能生效（只读系统环境变量会取不到）
        EncryptedStringTypeHandler.configure(masterKey);
        if (!ready) {
            log.warn("未配置 SECURITY_CONFIG_KEY，ENC(...) 密文配置将无法解密（当前配置未使用密文，不影响启动）");
        }
    }

    public boolean isReady() {
        return ready;
    }

    /** 加密明文，返回 ENC(Base64(iv + 密文)) */
    public String encrypt(String plain) {
        ensureReady();
        try {
            byte[] iv = new byte[IV_LENGTH];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(encrypted, 0, out, iv.length, encrypted.length);
            return PREFIX + Base64.getEncoder().encodeToString(out) + SUFFIX;
        } catch (Exception e) {
            throw new IllegalStateException("配置加密失败", e);
        }
    }

    /** 解密 ENC(...) 包裹的密文 */
    public String decrypt(String wrapped) {
        ensureReady();
        String body = wrapped.trim();
        if (body.startsWith(PREFIX) && body.endsWith(SUFFIX)) {
            body = body.substring(PREFIX.length(), body.length() - SUFFIX.length());
        }
        try {
            byte[] all = Base64.getDecoder().decode(body);
            byte[] iv = new byte[IV_LENGTH];
            System.arraycopy(all, 0, iv, 0, IV_LENGTH);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            byte[] plain = cipher.doFinal(all, IV_LENGTH, all.length - IV_LENGTH);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("配置解密失败：请检查 SECURITY_CONFIG_KEY 是否与加密时一致", e);
        }
    }

    /** 是否为 ENC(...) 密文 */
    public static boolean isEncrypted(String value) {
        return value != null && value.trim().startsWith(PREFIX) && value.trim().endsWith(SUFFIX);
    }

    private void ensureReady() {
        if (!ready) {
            throw new IllegalStateException("未配置 SECURITY_CONFIG_KEY，无法加解密配置");
        }
    }

    /** 主密钥做 SHA-256 派生固定 256 位密钥，避免直接使用弱口令长度 */
    private static byte[] derive(String masterKey) {
        if (masterKey == null || masterKey.isBlank()) {
            return null;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest(masterKey.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("主密钥派生失败", e);
        }
    }
}
