package com.zone.llmgateway.web.audit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 审计快照 apiKey 脱敏（design D7）：明文永不入审计，envKey 变量名不受影响。
 */
class AuditApiKeyMaskTest {

    @Test
    void mask_shouldReplaceApiKeyValues() {
        String json = "{\"code\":\"moonshot\",\"apiKey\":\"sk-super-secret-value\",\"envKey\":\"MOONSHOT_API_KEY\"}";
        String masked = AdminAuditAspect.maskApiKey(json);
        assertTrue(!masked.contains("sk-super-secret-value"), "明文被替换");
        assertTrue(masked.contains("\"apiKey\":\"***\""), "占位保留键名");
        assertTrue(masked.contains("\"envKey\":\"MOONSHOT_API_KEY\""), "envKey 变量名不受影响");
    }

    @Test
    void mask_shouldHandleWhitespaceAndEmpty() {
        assertEquals("{\"apiKey\":\"***\"}", AdminAuditAspect.maskApiKey("{\"apiKey\":\"x\"}"));
        assertEquals("{\"apiKey\" : \"***\"}", AdminAuditAspect.maskApiKey("{\"apiKey\" : \"x\"}"));
        assertEquals("{\"apiKey\":\"***\"}", AdminAuditAspect.maskApiKey("{\"apiKey\":\"\"}"), "空值同样占位（无害）");
        assertNull(AdminAuditAspect.maskApiKey(null));
    }

    @Test
    void mask_shouldCoverPlaintextField() {
        String json = "{\"id\":9,\"plaintext\":\"sk-llm-issued-once\",\"keyDisplay\":\"sk-llm-abc123\"}";
        String masked = AdminAuditAspect.maskApiKey(json);
        assertTrue(!masked.contains("sk-llm-issued-once"), "签发明文必须被遮蔽");
        assertTrue(masked.contains("\"plaintext\":\"***\""));
        assertTrue(masked.contains("\"keyDisplay\":\"sk-llm-abc123\""), "展示掩码不受影响");
    }

    @Test
    void mask_shouldNotAffectJsonWithoutApiKey() {
        String json = "{\"code\":\"zhipu\",\"displayName\":\"智谱\"}";
        assertEquals(json, AdminAuditAspect.maskApiKey(json));
    }
}
