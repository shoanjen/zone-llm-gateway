package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.gateway.AuditSink;
import com.zone.llmgateway.domain.gateway.IdentityAuthProvider;
import com.zone.llmgateway.domain.gateway.SessionTokenGateway;
import com.zone.llmgateway.domain.repository.LoginGuardRepository;
import com.zone.llmgateway.domain.repository.LoginIdentityRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.valueobject.AuditEntry;
import com.zone.llmgateway.service.manager.ActorContextHolder;
import com.zone.llmgateway.service.request.LoginCmd;
import com.zone.llmgateway.service.service.impl.AdminAuthAppServiceImpl;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 批 4 US4（T021）认证事件审计：login_success/login_fail（含 IP 锁计数语义）/lockout_triggered/
 * session_revoked（强制重置 vs 互斥踢线可区分）经 AuditSink 显式发射；载荷无口令形态（BCrypt/明文）。
 */
class AdminAuthAuditEventsTest {

    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final LoginGuardRepository loginGuard = mock(LoginGuardRepository.class);
    private final SessionTokenGateway sessionTokenGateway = mock(SessionTokenGateway.class);
    private final LoginIdentityRepository loginIdentityRepository = mock(LoginIdentityRepository.class);
    private final IdentityAuthProvider provider = mock(IdentityAuthProvider.class);
    private final AuditSink sink = mock(AuditSink.class);
    private AdminAuthAppServiceImpl svc;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.reset(sink);   // 字段级 mock 跨测试累积调用
        svc = new AdminAuthAppServiceImpl(memberRepository, loginGuard, sessionTokenGateway,
                loginIdentityRepository, List.of(provider), sink);
    }

    @AfterEach
    void tearDown() {
        ActorContextHolder.clear();
    }

    private Member activeAdmin() {
        Member m = new Member();
        m.setId(7L);
        m.setUsername("admin");
        m.setName("管理员");
        m.setPasswordHash(new BCryptPasswordEncoder().encode("pw-123456"));
        m.setGlobalRole(Member.ROLE_PLATFORM_ADMIN);
        m.setStatus(1);
        m.setSource(Member.SOURCE_LOCAL);
        return m;
    }

    private LoginCmd cmd(String user, String pass) {
        return new LoginCmd(user, pass, "10.2.3.4");
    }

    @SuppressWarnings("unchecked")
    private List<AuditEntry> captured() {
        ArgumentCaptor<AuditEntry> cap = ArgumentCaptor.forClass(AuditEntry.class);
        verify(sink, times(cap == null ? 0 : 1)).record(any(AuditEntry.class));
        return List.of();
    }

    @Test
    void loginSuccess_emitsWithActorAndNoPasswordShape() {
        when(memberRepository.findByUsername("admin")).thenReturn(activeAdmin());
        when(loginGuard.failCount("10.2.3.4")).thenReturn(0);
        when(loginGuard.lockedUntilEpochMs("10.2.3.4")).thenReturn(0L);

        svc.login(cmd("admin", "pw-123456"));

        ArgumentCaptor<AuditEntry> cap = ArgumentCaptor.forClass(AuditEntry.class);
        verify(sink).record(cap.capture());
        AuditEntry e = cap.getValue();
        assertEquals("login_success", e.action());
        assertEquals("auth", e.resourceType());
        assertEquals(Long.valueOf(7L), e.actorMemberId());
        assertEquals("admin", e.actorName());
        assertTrue(e.summary().contains("kicksOldSession"), "单端互斥语义可区分");
        assertFalse(e.summary().contains("pw-123456"), "明文口令零出现");
        assertFalse(e.summary().contains("$2a$"), "bcrypt 零出现");
    }

    @Test
    void loginFail_emitsWithFailsCount_thenLockoutAtThreshold() {
        when(memberRepository.findByUsername("admin")).thenReturn(activeAdmin());
        when(loginGuard.failCount("10.2.3.4")).thenReturn(0);
        when(loginGuard.lockedUntilEpochMs("10.2.3.4")).thenReturn(0L);
        when(loginGuard.recordFail("10.2.3.4")).thenReturn(4);

        assertThrows(ZoneBusinessException.class, () -> svc.login(cmd("admin", "wrong")));
        ArgumentCaptor<AuditEntry> cap = ArgumentCaptor.forClass(AuditEntry.class);
        verify(sink).record(cap.capture());
        assertEquals("login_fail", cap.getValue().action());
        assertNull(cap.getValue().actorMemberId(), "登录失败无成员身份");
        assertEquals("admin", cap.getValue().actorName(), "actorName=入参账号");
        assertTrue(cap.getValue().summary().contains("\"fails\":4"));

        // 第 5 次失败=触发锁定（锁定阈值既有逻辑旁挂事件）
        when(loginGuard.recordFail("10.2.3.4")).thenReturn(5);
        assertThrows(ZoneBusinessException.class, () -> svc.login(cmd("admin", "wrong")));
        ArgumentCaptor<AuditEntry> cap2 = ArgumentCaptor.forClass(AuditEntry.class);
        verify(sink, times(3)).record(cap2.capture());   // 总量=login_fail×2 + lockout
        assertEquals("login_fail", cap2.getAllValues().get(1).action());
        assertEquals("lockout_triggered", cap2.getAllValues().get(2).action(), "第 5 次失败触发锁定事件");
        assertTrue(cap2.getAllValues().get(2).summary().contains("lockSeconds"));
    }

    @Test
    void sessionRevoked_emitsTargetAndKind_distinguishableFromMutualExclusion() {
        ActorContextHolder.set(new com.zone.llmgateway.domain.valueobject.ActorContext(
                1L, "admin", "PLATFORM_ADMIN", List.of()));
        svc.revokeAllSessions(42L);
        ArgumentCaptor<AuditEntry> cap = ArgumentCaptor.forClass(AuditEntry.class);
        verify(sink).record(cap.capture());
        assertEquals("session_revoked", cap.getValue().action());
        assertEquals(Long.valueOf(1L), cap.getValue().actorMemberId(), "actor=执行下线的管理员");
        assertTrue(cap.getValue().summary().contains("\"targetMemberId\":42"));
        assertTrue(cap.getValue().summary().contains("\"kind\":\"forced_reset\""),
                "强制重置吊销与单端互斥踢线（login_success.kicksOldSession）可区分");
    }
}
