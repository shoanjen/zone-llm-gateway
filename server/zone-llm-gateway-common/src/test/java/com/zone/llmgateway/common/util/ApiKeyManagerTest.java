package com.zone.llmgateway.common.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ApiKeyManagerTest {

    @Test
    void generate_shouldFollowSkLlmFormat() {
        String key = ApiKeyManager.generate();
        assertTrue(key.startsWith("sk-llm-"));
        assertEquals(39, key.length(), "sk-llm-(7) + 32 hex");
        for (int i = 7; i < key.length(); i++) {
            char c = key.charAt(i);
            assertTrue((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'), "非法 hex 字符 " + c);
        }
    }

    @Test
    void hashAndVerify_shouldRoundtrip() {
        String key = ApiKeyManager.generate();
        String salt = ApiKeyManager.newSalt();
        String hash = ApiKeyManager.hash(salt, key);
        assertEquals(64, hash.length());
        assertTrue(ApiKeyManager.verify(salt, key, hash));
        assertNotEquals(hash, ApiKeyManager.hash(ApiKeyManager.newSalt(), key), "不同盐应得不同哈希");
    }

    @Test
    void displayOf_shouldKeepHead12AndTail4() {
        String key = ApiKeyManager.generate();
        String display = ApiKeyManager.displayOf(key);
        assertEquals(key.substring(0, 12) + "…" + key.substring(key.length() - 4), display);
        assertEquals(17, display.length());
    }
}
