package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.gateway.SessionTokenGateway;
import com.zone.llmgateway.domain.repository.LoginGuardRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.valueobject.AdminSession;
import com.zone.llmgateway.service.request.LoginCmd;
import com.zone.llmgateway.service.response.LoginRes;
import com.zone.llmgateway.service.service.impl.AdminAuthAppServiceImpl;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 管理面登录用例测试（批 2 T010 切成员模型）：按人登录/停用成员拒绝/IP 锁/会话签发带全局角色/登出/强制下线。
 */
class AdminAuthAppServiceImplTest {

    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final LoginGuardRepository loginGuard = mock(LoginGuardRepository.class);
    private final SessionTokenGateway sessionTokenGateway = mock(SessionTokenGateway.class);
    private final com.zone.llmgateway.domain.repository.LoginIdentityRepository loginIdentityRepository =
            mock(com.zone.llmgateway.domain.repository.LoginIdentityRepository.class);
    private final com.zone.llmgateway.domain.gateway.IdentityAuthProvider feishuProvider =
            mock(com.zone.llmgateway.domain.gateway.IdentityAuthProvider.class);
    private final com.zone.llmgateway.domain.gateway.AuditSink auditSink =
            mock(com.zone.llmgateway.domain.gateway.AuditSink.class);
    private final AdminAuthAppService service = new AdminAuthAppServiceImpl(memberRepository, loginGuard,
            sessionTokenGateway, loginIdentityRepository, java.util.List.of(feishuProvider), auditSink);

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

    @Test
    void login_shouldVerifyBcryptIssueTokenWithGlobalRoleAndRecordLogin() {
        Member member = activeAdmin();
        when(loginGuard.failCount("1.2.3.4")).thenReturn(0);
        when(memberRepository.findByUsername("admin")).thenReturn(member);
        when(sessionTokenGateway.issue("7", "admin", Member.ROLE_PLATFORM_ADMIN)).thenReturn("tok-1");

        LoginRes res = service.login(new LoginCmd("admin", "pw-123456", "1.2.3.4"));

        assertEquals("tok-1", res.token());
        assertEquals("admin", res.username());
        ArgumentCaptor<LocalDateTime> at = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(memberRepository).recordLogin(eq(7L), at.capture());
    }

    @Test
    void login_wrongPassword_shouldRecordFailAndThrowUnauthorized() {
        when(loginGuard.failCount("1.2.3.4")).thenReturn(0);
        when(memberRepository.findByUsername("admin")).thenReturn(activeAdmin());
        assertThrows(RuntimeException.class,
                () -> service.login(new LoginCmd("admin", "bad-pass", "1.2.3.4")));
        verify(loginGuard).recordFail("1.2.3.4");
        verify(sessionTokenGateway, never()).issue(anyString(), anyString(), anyString());
    }

    @Test
    void login_disabledMember_shouldRejectAsUnauthorized() {
        when(loginGuard.failCount("1.2.3.4")).thenReturn(0);
        Member member = activeAdmin();
        member.disable();
        when(memberRepository.findByUsername("admin")).thenReturn(member);
        assertThrows(RuntimeException.class,
                () -> service.login(new LoginCmd("admin", "pw-123456", "1.2.3.4")));
        verify(sessionTokenGateway, never()).issue(anyString(), anyString(), anyString());
    }

    @Test
    void login_ipLocked_shouldThrowForbiddenWithoutCredentialCheck() {
        when(loginGuard.failCount("1.2.3.4")).thenReturn(5);
        when(loginGuard.lockedUntilEpochMs("1.2.3.4")).thenReturn(System.currentTimeMillis() + 60_000);
        assertThrows(RuntimeException.class,
                () -> service.login(new LoginCmd("admin", "pw-123456", "1.2.3.4")));
        verify(memberRepository, never()).findByUsername(anyString());
    }

    @Test
    void revokeAllSessions_shouldDelegateGateway() {
        service.revokeAllSessions(7L);
        verify(sessionTokenGateway).revokeAllForUser("7");
    }

    @Test
    void currentSession_shouldMapUidAndUsername() {
        var res = service.currentSession(new AdminSession("7", "admin", "MEMBER"));
        assertEquals(7L, res.uid());
        assertEquals("admin", res.username());
    }

    // ===== US7 oauthLogin（T060）=====

    private void stubFeishu(String externalId, String phone, String email) {
        when(feishuProvider.source()).thenReturn("FEISHU");
        when(feishuProvider.exchangeIdentity("code-1", null)).thenReturn(
                new com.zone.llmgateway.domain.gateway.IdentityAuthProvider.ExternalIdentity(
                        externalId, "un_" + externalId, phone, email, "外部用户"));
    }

    @Test
    void oauthLogin_existingIdentity_issuesToken() {
        stubFeishu("ou_a", "13800000001", "a@corp.dev");
        when(loginGuard.failCount("1.2.3.4")).thenReturn(0);
        com.zone.llmgateway.domain.entity.LoginIdentity li = new com.zone.llmgateway.domain.entity.LoginIdentity();
        li.setMemberId(7L);
        li.setSource("FEISHU");
        li.setExternalId("ou_a");
        when(loginIdentityRepository.findByExternal("FEISHU", "ou_a")).thenReturn(li);
        when(memberRepository.findById(7L)).thenReturn(activeAdmin());
        when(sessionTokenGateway.issue("7", "admin", "PLATFORM_ADMIN")).thenReturn("tok-o");

        var res = service.oauthLogin(new com.zone.llmgateway.service.request.OAuthLoginCmd(
                "FEISHU", "code-1", null, "1.2.3.4"));

        assertEquals("tok-o", res.token());
        verify(memberRepository, never()).save(any());
        verify(loginIdentityRepository, never()).save(any());
    }

    @Test
    void oauthLogin_uniqueHit_bindsExistingMember() {
        stubFeishu("ou_b", "13800000002", "b@corp.dev");
        when(loginGuard.failCount("9.9.9.9")).thenReturn(0);
        when(loginIdentityRepository.findByExternal("FEISHU", "ou_b")).thenReturn(null);
        Member hit = activeAdmin();
        hit.setId(5L);
        hit.setUsername("localb");
        when(memberRepository.findByPhoneOrEmail("13800000002", "b@corp.dev")).thenReturn(java.util.List.of(hit));
        when(sessionTokenGateway.issue("5", "localb", "PLATFORM_ADMIN")).thenReturn("tok-b");

        var res = service.oauthLogin(new com.zone.llmgateway.service.request.OAuthLoginCmd(
                "FEISHU", "code-1", null, "9.9.9.9"));

        assertEquals("tok-b", res.token());
        ArgumentCaptor<com.zone.llmgateway.domain.entity.LoginIdentity> cap =
                ArgumentCaptor.forClass(com.zone.llmgateway.domain.entity.LoginIdentity.class);
        verify(loginIdentityRepository).save(cap.capture());
        assertEquals(5L, cap.getValue().getMemberId(), "唯一命中 → 自动绑定既有成员（FR-032）");
        assertEquals("ou_b", cap.getValue().getExternalId());
        verify(memberRepository, never()).save(any());
    }

    @Test
    void oauthLogin_noHit_createsMemberWithPlatformSource() {
        stubFeishu("ou_c", "13800000003", "c@corp.dev");
        when(loginGuard.failCount("8.8.8.8")).thenReturn(0);
        when(loginIdentityRepository.findByExternal("FEISHU", "ou_c")).thenReturn(null);
        when(memberRepository.findByPhoneOrEmail("13800000003", "c@corp.dev")).thenReturn(java.util.List.of());
        org.mockito.Mockito.doAnswer(inv -> {
            Member mm = inv.getArgument(0);
            mm.setId(42L);
            return null;
        }).when(memberRepository).save(any(Member.class));
        when(sessionTokenGateway.issue("42", "feishu_ou_c", "MEMBER")).thenReturn("tok-c");

        var res = service.oauthLogin(new com.zone.llmgateway.service.request.OAuthLoginCmd(
                "FEISHU", "code-1", null, "8.8.8.8"));

        assertEquals("tok-c", res.token());
        ArgumentCaptor<Member> mcap = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).save(mcap.capture());
        assertEquals(Member.SOURCE_FEISHU, mcap.getValue().getSource());
        assertEquals("feishu_ou_c", mcap.getValue().getUsername());
        assertEquals(Member.ROLE_MEMBER, mcap.getValue().getGlobalRole());
        ArgumentCaptor<com.zone.llmgateway.domain.entity.LoginIdentity> icap =
                ArgumentCaptor.forClass(com.zone.llmgateway.domain.entity.LoginIdentity.class);
        verify(loginIdentityRepository).save(icap.capture());
        assertEquals(42L, icap.getValue().getMemberId());
    }

    @Test
    void oauthLogin_multiHit_mergeConflict() {
        stubFeishu("ou_d", "13800000004", "d@corp.dev");
        when(loginGuard.failCount("7.7.7.7")).thenReturn(0);
        when(loginIdentityRepository.findByExternal("FEISHU", "ou_d")).thenReturn(null);
        Member m1 = activeAdmin();
        m1.setId(11L);
        Member m2 = activeAdmin();
        m2.setId(12L);
        m2.setUsername("other");
        when(memberRepository.findByPhoneOrEmail("13800000004", "d@corp.dev")).thenReturn(java.util.List.of(m1, m2));

        com.zone.middleware.common.exception.ZoneBusinessException ex = assertThrows(
                com.zone.middleware.common.exception.ZoneBusinessException.class,
                () -> service.oauthLogin(new com.zone.llmgateway.service.request.OAuthLoginCmd(
                        "FEISHU", "code-1", null, "7.7.7.7")));
        assertEquals("BIZ-7006", ex.getError().getCode(), "多命中无法确认同一人 → 拒绝静默合并（FR-034）");
        verify(loginIdentityRepository, never()).save(any());
        verify(sessionTokenGateway, never()).issue(any(), any(), any());
    }

    @Test
    void oauthLogin_lockedIp_rejectedBeforeProviderCall() {
        when(loginGuard.failCount("6.6.6.6")).thenReturn(5);
        when(loginGuard.lockedUntilEpochMs("6.6.6.6")).thenReturn(System.currentTimeMillis() + 60_000);
        assertThrows(com.zone.middleware.common.exception.ZoneBusinessException.class,
                () -> service.oauthLogin(new com.zone.llmgateway.service.request.OAuthLoginCmd(
                        "FEISHU", "code-1", null, "6.6.6.6")));
        verify(feishuProvider, never()).exchangeIdentity(any(), any());
    }

    @Test
    void oauthLogin_badCode_sourceUnavailableAndRecordFail() {
        when(feishuProvider.source()).thenReturn("FEISHU");
        when(loginGuard.failCount("5.5.5.5")).thenReturn(0);
        when(feishuProvider.exchangeIdentity("bad", null)).thenThrow(new IllegalStateException("invalid code"));

        com.zone.middleware.common.exception.ZoneBusinessException ex = assertThrows(
                com.zone.middleware.common.exception.ZoneBusinessException.class,
                () -> service.oauthLogin(new com.zone.llmgateway.service.request.OAuthLoginCmd(
                        "FEISHU", "bad", null, "5.5.5.5")));
        assertEquals("BIZ-7004", ex.getError().getCode());
        verify(loginGuard).recordFail("5.5.5.5");
    }

    @Test
    void oauthLogin_disabledBoundMember_rejected() {
        stubFeishu("ou_e", null, null);
        when(loginGuard.failCount("4.4.4.4")).thenReturn(0);
        com.zone.llmgateway.domain.entity.LoginIdentity li = new com.zone.llmgateway.domain.entity.LoginIdentity();
        li.setMemberId(7L);
        li.setSource("FEISHU");
        li.setExternalId("ou_e");
        when(loginIdentityRepository.findByExternal("FEISHU", "ou_e")).thenReturn(li);
        Member m = activeAdmin();
        m.disable();
        when(memberRepository.findById(7L)).thenReturn(m);

        assertThrows(com.zone.middleware.common.exception.ZoneBusinessException.class,
                () -> service.oauthLogin(new com.zone.llmgateway.service.request.OAuthLoginCmd(
                        "FEISHU", "code-1", null, "4.4.4.4")));
        verify(sessionTokenGateway, never()).issue(any(), any(), any());
    }
}
