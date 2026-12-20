package com.zone.llmgateway.domain.valueobject;

import com.alibaba.fastjson2.JSON;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AdminSession 会话载荷测试（批 2 T009）：suite rawJson 兼容（存量两键载荷解析 globalRole=null）
 * 与新载荷含 globalRole 的往返。
 */
class AdminSessionTest {

    @Test
    void legacyPayloadWithoutGlobalRole_parsesWithNullRole() {
        AdminSession s = JSON.parseObject("{\"userId\":\"1\",\"username\":\"admin\"}", AdminSession.class);
        assertEquals("1", s.userId());
        assertEquals("admin", s.username());
        assertNull(s.globalRole(), "存量会话无 globalRole 键，应解析为 null（web 层兜底查库）");
    }

    @Test
    void fullPayload_roundTripsGlobalRole() {
        AdminSession s = new AdminSession("7", "张三", "PLATFORM_ADMIN");
        String json = JSON.toJSONString(s);
        assertTrue(json.contains("globalRole"));
        AdminSession back = JSON.parseObject(json, AdminSession.class);
        assertEquals("7", back.userId());
        assertEquals("PLATFORM_ADMIN", back.globalRole());
    }
}
