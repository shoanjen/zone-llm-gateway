package com.zone.llmgateway.common.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * API Key 生成与哈希（FR-04 / NFR-04）：
 * 明文 = sk-llm- + 32 hex，仅签发时返回一次；
 * 库中只存 salt + SHA-256(salt+plaintext)，展示串 = 前 12 位…后 4 位。
 */
public final class ApiKeyManager {

    public static final String PREFIX = "sk-llm-";
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final char[] SALT_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private ApiKeyManager() {
    }

    /**
     * 生成明文密钥，如 sk-llm-a1b2...（32 hex）。
     */
    public static String generate() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return PREFIX + toHex(bytes);
    }

    /**
     * 16 字符随机盐。
     */
    public static String newSalt() {
        char[] out = new char[16];
        for (int i = 0; i < out.length; i++) {
            out[i] = SALT_CHARS[RANDOM.nextInt(SALT_CHARS.length)];
        }
        return new String(out);
    }

    /**
     * SHA-256(salt + plaintext)，返回 64 位小写 hex。
     */
    public static String hash(String salt, String plaintext) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(salt.getBytes(StandardCharsets.UTF_8));
            md.update(plaintext.getBytes(StandardCharsets.UTF_8));
            return toHex(md.digest());
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /**
     * 常量时间校验。
     */
    public static boolean verify(String salt, String plaintext, String expectedHash) {
        return MessageDigest.isEqual(hash(salt, plaintext).getBytes(StandardCharsets.UTF_8),
                expectedHash.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 展示串：前 12 位…后 4 位（如 sk-llm-ab12c…8f3d）。
     */
    public static String displayOf(String plaintext) {
        return plaintext.substring(0, 12) + "…" + plaintext.substring(plaintext.length() - 4);
    }

    private static String toHex(byte[] bytes) {
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            out[i * 2] = HEX[(bytes[i] >>> 4) & 0x0F];
            out[i * 2 + 1] = HEX[bytes[i] & 0x0F];
        }
        return new String(out);
    }
}
