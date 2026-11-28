package com.zone.llmgateway.common.util;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class SensitiveMaskerTest {

    @Test
    void maskPhone_shouldKeepHeadAndTail() {
        assertEquals("联系电话 138****5678 请回电", SensitiveMasker.maskPhone("联系电话 13812345678 请回电"));
        assertFalse(SensitiveMasker.maskPhone("13912345678").contains("13912345678"));
        // 14 位数字不是手机号，不应误伤
        assertEquals("12345678901234", SensitiveMasker.maskPhone("12345678901234"));
    }

    @Test
    void maskEmail_shouldKeepTwoCharsOfLocalPart() {
        String out = SensitiveMasker.maskEmail("send to shoanjen@example.com thanks");
        assertTrue(out.contains("sh***@example.com"));
        assertFalse(out.contains("shoanjen@example.com"));
    }

    @Test
    void maskSecret_shouldMaskSkAndAkid() {
        String out = SensitiveMasker.maskAll("key=sk-f5443abcdefghij8877 and AKIDqbCd1234567890");
        assertFalse(out.contains("sk-f5443abcdefghij8877"));
        assertFalse(out.contains("AKIDqbCd1234567890"));
        assertTrue(out.contains("sk-f54****"), "保留前 6 位: " + out);
        assertTrue(out.contains("AKIDqb****"));
    }

    @Test
    void truncate_shouldCutOnUtf8BoundaryAndAppendSuffix() {
        String text = "模型你好，这是一段中文消息用于测试截断逻辑";
        String out = SensitiveMasker.truncate(text, 30);
        assertTrue(out.endsWith("…(truncated)"));
        assertTrue(out.getBytes(StandardCharsets.UTF_8).length <= 30);
        // 可正常还原前缀（无乱码字符）
        assertTrue(out.startsWith("模型你好"));
    }

    @Test
    void truncate_shouldKeepShortTextUntouched() {
        String text = "短文本";
        assertEquals(text, SensitiveMasker.truncate(text, 100));
    }
}
