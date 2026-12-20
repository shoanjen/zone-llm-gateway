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
    private final AdminAuthAppService service =
            new AdminAuthAppServiceImpl(memberRepository, loginGuard, sessionTokenGateway);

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
}
