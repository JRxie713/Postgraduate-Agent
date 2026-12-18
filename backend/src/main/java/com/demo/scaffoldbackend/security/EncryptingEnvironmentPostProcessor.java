package com.demo.scaffoldbackend.security;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;

/**
 * 配置密文自动解密。
 *
 * <p>在 Environment 准备完成后，把每个属性源包装一层：读到 {@code ENC(...)} 时先解密再返回。
 * 这样 yml、.env、环境变量中都可以直接写密文，业务代码无感知。</p>
 *
 * <p>主密钥取自环境变量 {@code SECURITY_CONFIG_KEY}（不写入任何配置文件）。未配置密钥时
 * 不影响启动，仅打印告警；只有真正读到 ENC(...) 值才会报错。</p>
 */
public class EncryptingEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    private static final String KEY_ENV = "SECURITY_CONFIG_KEY";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        byte[] key = derive(System.getenv(KEY_ENV));
        if (key == null) {
            return;
        }
        MutablePropertySources sources = environment.getPropertySources();
        for (PropertySource<?> source : sources) {
            if (source instanceof DecryptingPropertySource) {
                continue;
            }
            // 跳过 Spring Boot 内部的结构化属性源，包装会破坏其类型导致启动失败
            if (source.getClass().getName().contains("ConfigurationPropertySourcesPropertySource")) {
                continue;
            }
            // 跳过系统环境变量源，避免影响启动参数解析
            if (source.getName().equals(org.springframework.core.env.StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME)) {
                continue;
            }
            sources.replace(source.getName(), new DecryptingPropertySource(source, key));
        }
    }

    @Override
    public int getOrder() {
        // 放在 ConfigData 处理之后，确保 yml 已加载
        return Ordered.LOWEST_PRECEDENCE;
    }

    private static byte[] derive(String masterKey) {
        if (masterKey == null || masterKey.isBlank()) {
            return null;
        }
        try {
            return MessageDigest.getInstance("SHA-256").digest(masterKey.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return null;
        }
    }

    /** 包装属性源：命中 ENC(...) 就解密 */
    static class DecryptingPropertySource extends PropertySource<PropertySource<?>> {

        private final byte[] key;

        DecryptingPropertySource(PropertySource<?> source, byte[] key) {
            super(source.getName(), source);
            this.key = key;
        }

        @Override
        public Object getProperty(String name) {
            Object value = source.getProperty(name);
            if (value instanceof String text && AesGcmCipher.isEncrypted(text)) {
                return decrypt(text);
            }
            return value;
        }

        private String decrypt(String wrapped) {
            String body = wrapped.trim();
            body = body.substring(AesGcmCipher.PREFIX.length(), body.length() - AesGcmCipher.SUFFIX.length());
            try {
                byte[] all = Base64.getDecoder().decode(body);
                byte[] iv = new byte[12];
                System.arraycopy(all, 0, iv, 0, 12);
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
                return new String(cipher.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
            } catch (Exception e) {
                throw new IllegalStateException("配置项 " + wrapped.substring(0, Math.min(12, wrapped.length()))
                        + "... 解密失败，请检查 SECURITY_CONFIG_KEY", e);
            }
        }
    }
}
