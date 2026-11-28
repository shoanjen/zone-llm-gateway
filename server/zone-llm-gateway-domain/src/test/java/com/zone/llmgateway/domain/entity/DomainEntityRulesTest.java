package com.zone.llmgateway.domain.entity;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 领域实体规则测试：自管理面控制器/数据面管线提炼的不变式。
 * 断言语义与原控制器实现一致（owner 不可改/绑定须启用/名称兜底等）。
 */
class DomainEntityRulesTest {

    private static Route enabledRoute(long id) {
        Route r = new Route();
        r.setId(id);
        r.setAlias("r-" + id);
        r.setStatus(1);
        return r;
    }

    private static Route disabledRoute(long id) {
        Route r = enabledRoute(id);
        r.setStatus(0);
        return r;
    }

    // ===== ApiKey =====

    @Test
    void apiKey_nameNormalize_defaultsToDefault() {
        assertEquals("default", ApiKey.normalizeName(null));
        assertEquals("default", ApiKey.normalizeName("  "));
        assertEquals("my-key", ApiKey.normalizeName(" my-key "));
    }

    @Test
    void apiKey_ownerAbsentOnIssue_staysAbsent() {
        ApiKey k = new ApiKey();
        assertFalse(k.hasOwner());
    }

    @Test
    void apiKey_ownerBackfill_onlyWhenAbsent() {
        ApiKey k = new ApiKey();
        k.applyOwnerIfAbsent("alice");
        assertEquals("alice", k.getOwner());
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> k.applyOwnerIfAbsent("bob"));
        assertTrue(ex.getMessage().contains("不可修改"));
    }

    @Test
    void apiKey_ownerOver64Chars_rejected() {
        ApiKey k = new ApiKey();
        assertThrows(IllegalStateException.class, () -> k.applyOwnerIfAbsent("x".repeat(65)));
        assertDoesNotThrow(() -> ApiKey.assertOwnerValid("x".repeat(64)));
    }

    @Test
    void apiKey_routeOverride_requiresEnabledRoute() {
        ApiKey k = new ApiKey();
        k.bindRouteOverride(enabledRoute(7));
        assertEquals(7L, k.getRouteId());
        assertThrows(IllegalStateException.class, () -> k.bindRouteOverride(disabledRoute(8)));
        assertThrows(IllegalStateException.class, () -> k.bindRouteOverride(null));
        k.clearRouteOverride();
        assertNull(k.getRouteId());
    }

    @Test
    void apiKey_usableAt_checksStatusAndExpiry() {
        ApiKey k = new ApiKey();
        k.setStatus(1);
        k.setExpireAt(LocalDateTime.now().plusHours(1));
        assertTrue(k.usableAt(LocalDateTime.now()));
        k.setExpireAt(LocalDateTime.now().minusHours(1));
        assertFalse(k.usableAt(LocalDateTime.now()));
        k.setStatus(0);
        k.setExpireAt(null);
        assertFalse(k.usableAt(LocalDateTime.now()));
    }

    @Test
    void apiKey_matches_verifiesSaltedSha256() {
        // 与 ApiKeyManager 口径一致：SHA-256(salt + plaintext) hex
        ApiKey k = new ApiKey();
        k.setSalt("s1");
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            md.update("s1".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            md.update("sk-llm-test".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format("%02x", b));
            k.setKeyHash(sb.toString());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        assertTrue(k.matches("sk-llm-test"));
        assertFalse(k.matches("sk-llm-other"));
    }

    // ===== App =====

    @Test
    void app_quotaGuards_nullMeansUnlimited() {
        App a = new App();
        assertTrue(a.withinDailyQuota(Long.MAX_VALUE));
        a.setDailyTokenQuota(1000L);
        assertTrue(a.withinDailyQuota(999));
        assertFalse(a.withinDailyQuota(1000));
    }

    @Test
    void app_defaultRouteBinding_requiresEnabledRoute() {
        App a = new App();
        a.bindDefaultRoute(enabledRoute(3));
        assertEquals(3L, a.getDefaultRouteId());
        assertThrows(IllegalStateException.class, () -> a.bindDefaultRoute(disabledRoute(4)));
        a.clearDefaultRoute();
        assertNull(a.getDefaultRouteId());
    }

    // ===== Route =====

    @Test
    void route_nameNormalize_fallsBackToAlias() {
        assertEquals("chat-alias", Route.normalizeName(null, "chat-alias"));
        assertEquals("中文名", Route.normalizeName("中文名", "chat-alias"));
    }

    @Test
    void route_nameMaxLength64() {
        Route r = new Route();
        assertThrows(IllegalStateException.class, () -> r.applyName("n".repeat(65)));
        assertDoesNotThrow(() -> r.applyName("n".repeat(64)));
    }

    @Test
    void route_effectiveMaxFailover_nullOrInvalid_usesFallback() {
        Route r = new Route();
        assertEquals(3, r.effectiveMaxFailover(3));
        r.setMaxFailover(5);
        assertEquals(5, r.effectiveMaxFailover(3));
        r.setMaxFailover(-1);
        assertEquals(3, r.effectiveMaxFailover(3));
    }

    // ===== Channel =====

    @Test
    void channel_credentialConsistency_envRefRequiresRef() {
        Channel c = new Channel();
        c.setCredentialMode("ENV_REF");
        assertThrows(IllegalStateException.class, c::assertCredentialConsistent);
        c.setCredentialRef("ZHIPU_API_KEY");
        assertDoesNotThrow(c::assertCredentialConsistent);
    }

    @Test
    void channel_effectiveTimeout_nullUsesFallback() {
        Channel c = new Channel();
        assertEquals(8000, c.effectiveTimeoutMs(8000));
        c.setTimeoutMs(15000);
        assertEquals(15000, c.effectiveTimeoutMs(8000));
    }

    // ===== QuotaCheckpoint / Notification / AdminUser =====

    @Test
    void quotaCheckpoint_accumulates() {
        QuotaCheckpoint cp = new QuotaCheckpoint();
        cp.accumulate(100);
        cp.accumulate(50);
        assertEquals(150, cp.usedTokens());
    }

    @Test
    void notification_markRead_isIdempotent() {
        Notification n = new Notification();
        n.markRead();
        LocalDateTime first = n.getReadAt();
        n.markRead();
        assertEquals(first, n.getReadAt());
    }

    @Test
    void adminUser_isActive_checksStatus() {
        AdminUser u = new AdminUser();
        u.setStatus(1);
        assertTrue(u.isActive());
        u.disable();
        assertFalse(u.isActive());
    }
}
