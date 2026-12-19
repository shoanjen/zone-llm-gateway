package com.zone.llmgateway.web.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SPA 路由回退判定纯函数用例：控制台路由回退、接口/资产路径绝不回退（保留前缀 + 扩展名双条件）。
 */
class SpaForwardResolverTest {

    @Test
    void spaRoutesWithoutExtension_shouldForward() {
        assertTrue(SpaForwardResolver.isForwardCandidate("/apps"));
        assertTrue(SpaForwardResolver.isForwardCandidate("/a/b/c"));
        assertTrue(SpaForwardResolver.isForwardCandidate("/stats/playground"));
        assertTrue(SpaForwardResolver.isForwardCandidate("/login"));
    }

    @Test
    void reservedPrefixesAndExtensions_shouldNotForward() {
        assertFalse(SpaForwardResolver.isForwardCandidate("/api/admin/v1/apps"));
        assertFalse(SpaForwardResolver.isForwardCandidate("/v1/chat/completions"));
        assertFalse(SpaForwardResolver.isForwardCandidate("/actuator/health"));
        assertFalse(SpaForwardResolver.isForwardCandidate("/doc.html"));
        assertFalse(SpaForwardResolver.isForwardCandidate("/swagger-ui/index.html"));
        assertFalse(SpaForwardResolver.isForwardCandidate("/v3/api-docs"));
        assertFalse(SpaForwardResolver.isForwardCandidate("/webjars/x.js"));
        assertFalse(SpaForwardResolver.isForwardCandidate("/assets/app-1.js"));
        assertFalse(SpaForwardResolver.isForwardCandidate("/unknown.json"));
        assertFalse(SpaForwardResolver.isForwardCandidate(""));
        assertFalse(SpaForwardResolver.isForwardCandidate(null));
    }
}
