package com.zone.llmgateway.common.util;

import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class AesGcmTest {

    private static final SecretKey KEY = AesGcm.deriveKey("unit-test-secret");

    @Test
    void encryptDecrypt_shouldRoundtrip() {
        String plain = "ZHIPU_API_KEY_plaintext_value";
        String cipher = AesGcm.encrypt(plain, KEY);
        assertNotEquals(plain, cipher);
        assertDoesNotThrow(() -> Base64.getDecoder().decode(cipher));
        assertEquals(plain, AesGcm.decrypt(cipher, KEY));
    }

    @Test
    void decrypt_shouldFailOnTamperedCipher() {
        String cipher = AesGcm.encrypt("secret", KEY);
        byte[] bytes = Base64.getDecoder().decode(cipher);
        bytes[bytes.length - 1] ^= 0x01; // 篡改最后一个字节
        String tampered = Base64.getEncoder().encodeToString(bytes);
        assertThrows(IllegalStateException.class, () -> AesGcm.decrypt(tampered, KEY));
    }

    @Test
    void decrypt_shouldFailOnDifferentMasterKey() {
        String cipher = AesGcm.encrypt("secret", KEY);
        SecretKey other = AesGcm.deriveKey("another-secret");
        assertThrows(IllegalStateException.class, () -> AesGcm.decrypt(cipher, other));
    }

    @Test
    void resolveMasterKey_shouldFallbackToDevDerivedKey() {
        // env 缺失（传 null）→ dev 派生值，确定性可复算
        SecretKey dev = AesGcm.resolveMasterKey(null);
        assertEquals(AesGcm.deriveKey("dev-master-key-llm-gateway"), dev);
        SecretKey explicit = AesGcm.resolveMasterKey("custom-secret");
        assertEquals(AesGcm.deriveKey("custom-secret"), explicit);
    }
}
