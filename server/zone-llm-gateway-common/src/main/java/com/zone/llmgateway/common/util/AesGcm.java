package com.zone.llmgateway.common.util;

import com.zone.middleware.log.ZoneLog;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AES-256-GCM 渠道凭据加解密（design D8）。
 * 密文格式 = base64(iv[12] || ciphertext+tag)。
 * 主密钥：优先取环境变量 LLM_GW_MASTER_KEY；缺省使用 dev 派生值并打 WARN。
 */
public final class AesGcm {

    public static final String MASTER_KEY_ENV = "LLM_GW_MASTER_KEY";
    private static final String DEV_FALLBACK = "dev-master-key-llm-gateway";
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private AesGcm() {
    }

    /**
     * 由口令派生 32 字节主密钥（SHA-256）。
     */
    public static SecretKey deriveKey(String secret) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] key = md.digest(secret.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(key, "AES");
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /**
     * 解析主密钥：env 优先，缺省 dev 值 + WARN。
     */
    public static SecretKey resolveMasterKey(String envValue) {
        if (envValue == null || envValue.isBlank()) {
            ZoneLog.warn("AesGcm", "resolveMasterKey", "LLM_GW_MASTER_KEY 未配置，使用 dev 派生主密钥（仅限开发环境；生产请先配置环境变量 LLM_GW_MASTER_KEY）");
            return deriveKey(DEV_FALLBACK);
        }
        return deriveKey(envValue);
    }

    public static String encrypt(String plaintext, SecretKey key) {
        try {
            byte[] iv = new byte[IV_LEN];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[IV_LEN + ct.length];
            System.arraycopy(iv, 0, out, 0, IV_LEN);
            System.arraycopy(ct, 0, out, IV_LEN, ct.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            throw new IllegalStateException("AES-GCM encrypt failed", e);
        }
    }

    public static String decrypt(String base64, SecretKey key) {
        try {
            byte[] all = Base64.getDecoder().decode(base64);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, all, 0, IV_LEN));
            byte[] pt = cipher.doFinal(all, IV_LEN, all.length - IV_LEN);
            return new String(pt, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("AES-GCM decrypt failed（密文篡改或主密钥不匹配）", e);
        }
    }
}
