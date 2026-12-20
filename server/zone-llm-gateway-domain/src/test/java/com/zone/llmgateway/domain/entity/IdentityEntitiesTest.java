package com.zone.llmgateway.domain.entity;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 身份域实体规则测试（批 2 T004）：状态语义/常量值/外部账号生成规则。
 * 断言语义来自 data-model.md 不变式与 V3 迁移列定义。
 */
class IdentityEntitiesTest {

    // ===== Member =====

    @Test
    void member_isActive_onlyWhenStatusOne() {
        Member m = new Member();
        m.setStatus(1);
        assertTrue(m.isActive());
        m.setStatus(0);
        assertFalse(m.isActive());
        m.setStatus(null);
        assertFalse(m.isActive());
    }

    @Test
    void member_disableEnable_transitions() {
        Member m = new Member();
        m.setStatus(1);
        m.disable();
        assertFalse(m.isActive());
        m.enable();
        assertTrue(m.isActive());
    }

    @Test
    void member_recordLogin_setsLastLoginAt() {
        Member m = new Member();
        LocalDateTime at = LocalDateTime.of(2026, 12, 20, 12, 0);
        m.recordLogin(at);
        assertEquals(at, m.getLastLoginAt());
    }

    @Test
    void member_roleAndSourceConstants_matchSchema() {
        assertEquals("PLATFORM_ADMIN", Member.ROLE_PLATFORM_ADMIN);
        assertEquals("MEMBER", Member.ROLE_MEMBER);
        assertEquals("READ_ONLY", Member.ROLE_READ_ONLY);
        assertEquals("LOCAL", Member.SOURCE_LOCAL);
        assertEquals("FEISHU", Member.SOURCE_FEISHU);
        assertEquals("WECOM", Member.SOURCE_WECOM);
        assertEquals("DINGTALK", Member.SOURCE_DINGTALK);
        assertEquals("SYNC", Member.SOURCE_SYNC);
    }

    @Test
    void member_externalUsername_prefixesLowercaseSource() {
        String username = Member.externalUsername(Member.SOURCE_FEISHU, "ou_1234567890abcdef1234567890ab");
        assertEquals("feishu_ou_1234567890abcdef1234567890ab", username);
    }

    @Test
    void member_externalUsername_over64Chars_rejected() {
        // 极端长外部 id（64 上限减前缀后放不下）→ 违反列约束，实体层拒绝
        assertThrows(IllegalStateException.class,
                () -> Member.externalUsername(Member.SOURCE_FEISHU, "x".repeat(70)));
    }

    // ===== Team =====

    @Test
    void team_isActive_disableEnable_sameStatusSemantics() {
        Team t = new Team();
        t.setStatus(1);
        assertTrue(t.isActive());
        t.disable();
        assertFalse(t.isActive());
        t.enable();
        assertTrue(t.isActive());
        assertEquals("LOCAL", Team.SOURCE_LOCAL);
    }

    // ===== TeamMember =====

    @Test
    void teamMember_roleConstants_matchSchema() {
        assertEquals("TEAM_ADMIN", TeamMember.ROLE_TEAM_ADMIN);
        assertEquals("MEMBER", TeamMember.ROLE_MEMBER);
    }

    // ===== LoginIdentity / IdentitySource / SyncRun =====

    @Test
    void loginIdentity_sourceExcludesLocal() {
        // 登录身份只挂外部源；本地登录凭据在 gw_member.password_hash
        assertThrows(IllegalStateException.class,
                () -> LoginIdentity.assertSourceSupported(Member.SOURCE_LOCAL));
        assertDoesNotThrowSource(LoginIdentity.class, Member.SOURCE_FEISHU);
        assertDoesNotThrowSource(LoginIdentity.class, Member.SOURCE_WECOM);
        assertDoesNotThrowSource(LoginIdentity.class, Member.SOURCE_DINGTALK);
    }

    @Test
    void identitySource_isEnabled_onlyWhenEnabledOne() {
        IdentitySource s = new IdentitySource();
        s.setEnabled(1);
        assertTrue(s.isEnabled());
        s.setEnabled(0);
        assertFalse(s.isEnabled());
        s.setEnabled(null);
        assertFalse(s.isEnabled());
    }

    @Test
    void syncRun_statusAndTriggerConstants_matchSchema() {
        assertEquals("MANUAL", SyncRun.TRIGGER_MANUAL);
        assertEquals("SCHEDULED", SyncRun.TRIGGER_SCHEDULED);
        assertEquals("OK", SyncRun.STATUS_OK);
        assertEquals("PARTIAL", SyncRun.STATUS_PARTIAL);
        assertEquals("FAILED", SyncRun.STATUS_FAILED);
    }

    private static void assertDoesNotThrowSource(Class<LoginIdentity> type, String source) {
        LoginIdentity.assertSourceSupported(source); // 不抛即通过
    }
}
