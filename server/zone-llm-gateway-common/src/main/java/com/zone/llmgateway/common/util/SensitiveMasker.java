package com.zone.llmgateway.common.util;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 日志摘要脱敏与截断（NFR-04）：手机号 / 邮箱 / AK-SK 形态密钥打码 + UTF-8 安全截断。
 */
public final class SensitiveMasker {

    private static final Pattern PHONE = Pattern.compile("(?<![\\d*])1[3-9]\\d{9}(?!\\d)");
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9.-]{1,255}\\.[A-Za-z]{2,12}");
    private static final Pattern SECRET = Pattern.compile("(sk-[A-Za-z0-9_-]{12,}|AKID[A-Za-z0-9]{10,})");

    private SensitiveMasker() {
    }

    /**
     * 对请求摘要执行全量脱敏。
     */
    public static String maskAll(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String out = maskSecret(text);
        out = maskPhone(out);
        out = maskEmail(out);
        return out;
    }

    public static String maskPhone(String text) {
        Matcher m = PHONE.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String p = m.group();
            m.appendReplacement(sb, p.substring(0, 3) + "****" + p.substring(7));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    public static String maskEmail(String text) {
        Matcher m = EMAIL.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String e = m.group();
            int at = e.indexOf('@');
            String local = e.substring(0, at);
            String head = local.length() <= 2 ? local.substring(0, 1) : local.substring(0, 2);
            m.appendReplacement(sb, head + "***" + e.substring(at));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    public static String maskSecret(String text) {
        Matcher m = SECRET.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String s = m.group();
            m.appendReplacement(sb, s.substring(0, 6) + "****");
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /**
     * UTF-8 字符安全截断，超长时追加 "…(truncated)"。
     */
    public static String truncate(String text, int maxBytes) {
        if (text == null || text.getBytes(StandardCharsets.UTF_8).length <= maxBytes) {
            return text;
        }
        String suffix = "…(truncated)";
        int limit = maxBytes - suffix.getBytes(StandardCharsets.UTF_8).length;
        if (limit <= 0) {
            return suffix;
        }
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        int end = limit;
        // 回退到完整 UTF-8 字符边界
        while (end > 0 && (bytes[end] & 0xC0) == 0x80) {
            end--;
        }
        return new String(bytes, 0, end, StandardCharsets.UTF_8) + suffix;
    }
}
