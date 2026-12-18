package com.demo.scaffoldbackend.security;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Base64;

/**
 * 敏感字段加解密 TypeHandler。
 *
 * <p>写入时加密并加 {@code ENCF:} 前缀，读取时按前缀解密；历史明文数据原样返回，
 * 无需一次性刷库。</p>
 *
 * <p><b>注意</b>：本类刻意不加 {@code @Component}，只通过实体字段上的
 * {@code @TableField(typeHandler = ...)} 显式启用。若注册为容器 Bean，
 * MyBatis 会把它当作 String 的全局 TypeHandler，导致所有字符串列都被加密。</p>
 */
public class EncryptedStringTypeHandler extends BaseTypeHandler<String> {

    /** 字段密文前缀 */
    public static final String PREFIX = "ENCF:";

    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;

    /** 密钥来源：优先用 Spring 注入的主密钥（yml / .env 都生效），未注入时回退到系统环境变量 */
    private static volatile byte[] key = derive(System.getenv("SECURITY_CONFIG_KEY"));

    /**
     * 由 Spring 启动时注入主密钥。
     *
     * <p>本类不能被容器管理（否则会变成 String 全局 TypeHandler），所以用静态入口接收
     * {@code security.config-crypto.key}。只读系统环境变量的话，写在 backend/.env 里的密钥取不到，
     * 字段加密会静默退化为明文。</p>
     */
    public static void configure(String masterKey) {
        key = derive(masterKey);
    }

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setString(i, encrypt(parameter));
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return decrypt(rs.getString(columnName));
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return decrypt(rs.getString(columnIndex));
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return decrypt(cs.getString(columnIndex));
    }

    private static String encrypt(String plain) {
        if (plain == null || key == null || plain.startsWith(PREFIX)) {
            return plain;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(encrypted, 0, out, iv.length, encrypted.length);
            return PREFIX + Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            throw new IllegalStateException("字段加密失败", e);
        }
    }

    private static String decrypt(String stored) {
        if (stored == null || !stored.startsWith(PREFIX) || key == null) {
            return stored;
        }
        try {
            byte[] all = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            byte[] iv = new byte[IV_LENGTH];
            System.arraycopy(all, 0, iv, 0, IV_LENGTH);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(all, IV_LENGTH, all.length - IV_LENGTH), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "【解密失败】";
        }
    }

    private static byte[] derive(String masterKey) {
        if (masterKey == null || masterKey.isBlank()) {
            return null;
        }
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(("FIELD:" + masterKey).getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return null;
        }
    }
}

