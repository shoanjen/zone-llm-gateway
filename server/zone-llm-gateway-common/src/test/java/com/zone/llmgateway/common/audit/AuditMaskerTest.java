package com.zone.llmgateway.common.audit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 批 4 T006：掩码器双层规则——字段名黑名单（大小写不敏感）、值形态（明文钥/bcrypt/长密钥串）、
 * 掩码展示态保留、截断标记。
 */
class AuditMaskerTest {

    @Test
    void blacklistKeys_masked_caseInsensitive() {
        String in = "{\"password\":\"p@ss\",\"PlainTextColor\":\"x\",\"mySecret\":\"abc\",\"keyHash\":\"deadbeef\",\"apiKey\":\"sk-stuff\"}";
        String out = AuditMasker.mask(in, 0);
        assertFalse(out.contains("p@ss"));
        assertFalse(out.contains("abc"));
        assertFalse(out.contains("deadbeef"));
        assertFalse(out.contains("sk-stuff"));
        assertEquals(5, out.split("••••", -1).length - 1);
        // 键名保留（只替值）
        assertTrue(out.contains("\"password\""));
        assertTrue(out.contains("\"PlainTextColor\""));
    }

    @Test
    void valueShapes_fullyMasked() {
        String in = "{\"k\":\"sk-llm-9f2c88b41a7e4d0cb6f1a9d3e5c70912\",\"h\":\"$2a$10$N9qo8uLOickgx2ZMRZoMyeIjPAgpRqYCGiw.ABcDeFgHiJkLmNoPq\"}";
        String out = AuditMasker.mask(in, 0);
        assertFalse(out.contains("9f2c88b41a7e4d0cb6f1a9d3e5c70912"), "明文钥全串须替");
        assertFalse(out.contains("N9qo8uLOickgx2ZMRZoMye"), "bcrypt 须替");
        assertEquals(2, out.split("••••", -1).length - 1);
    }

    @Test
    void longSecretish_replaced_displayFormKept() {
        String in = "{\"a\":\"0123456789abcdef01234567\",\"b\":\"sk-llm-7b97…2953\"}";
        String out = AuditMasker.mask(in, 0);
        assertFalse(out.contains("0123456789abcdef01234567"), "24+ 连续串须替");
        assertTrue(out.contains("sk-llm-7b97…2953"), "掩码展示态（≤17 字符含省略号）保留");
    }

    @Test
    void truncation_marksWhenOverLimit() {
        StringBuilder sb = new StringBuilder("{\"d\":\"");
        sb.append("描述".repeat(150));   // 非密钥状字符，纯验证截断
        sb.append("\"}");
        String out = AuditMasker.mask(sb.toString(), 100);
        assertTrue(out.length() <= 100);
        assertTrue(out.contains("\"_truncated\":true"));
    }

    @Test
    void benignPayload_untouched() {
        String in = "{\"name\":\"gated-key\",\"appId\":2,\"qpmLimit\":10}";
        assertEquals(in, AuditMasker.mask(in, 0));
    }
}
