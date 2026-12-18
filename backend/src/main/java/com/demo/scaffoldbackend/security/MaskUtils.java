package com.demo.scaffoldbackend.security;

/**
 * 敏感信息脱敏工具。
 *
 * <p>用于管理端接口返回时隐藏手机号、邮箱的中段，避免管理员界面批量泄露用户联系方式。</p>
 */
public final class MaskUtils {

    private MaskUtils() {
    }

    /** 手机号：保留前 3 位与后 4 位，如 138****1234 */
    public static String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    /** 邮箱：保留首字符与域名，如 z***@qq.com */
    public static String maskEmail(String email) {
        if (email == null || !email.contains("@")) {
            return email;
        }
        int at = email.indexOf('@');
        String name = email.substring(0, at);
        if (name.length() <= 1) {
            return "*" + email.substring(at);
        }
        return name.charAt(0) + "***" + email.substring(at);
    }
}
