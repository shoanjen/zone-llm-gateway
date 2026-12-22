package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.entity.TeamMember;
import com.zone.llmgateway.domain.gateway.SessionTokenGateway;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.domain.repository.LoginIdentityRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.TeamMemberRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.service.request.ChangePasswordReq;
import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.MemberStatusReq;
import com.zone.llmgateway.service.request.MemberTeamsReq;
import com.zone.llmgateway.service.request.MemberUpsertReq;
import com.zone.llmgateway.service.request.ResetPasswordReq;
import com.zone.llmgateway.service.request.TransferKeysReq;
import com.zone.llmgateway.service.response.MemberRes;
import com.zone.llmgateway.service.response.ResetPasswordRes;
import com.zone.llmgateway.service.service.impl.MemberAdminServiceImpl;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 成员名册用例测试（批 2 US2/T024）：唯一键冲突/最后平台管理员守卫（BIZ-7005）/
 * 停用级联（密钥全停+会话吊销）/启用不恢复密钥/移交/重置密码生成与吊销/团队全量重设/绑定解绑（FR-007~FR-011）。
 */
class MemberAdminServiceImplTest {

    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final TeamRepository teamRepository = mock(TeamRepository.class);
    private final TeamMemberRepository teamMemberRepository = mock(TeamMemberRepository.class);
    private final ApiKeyRepository apiKeyRepository = mock(ApiKeyRepository.class);
    private final LoginIdentityRepository loginIdentityRepository = mock(LoginIdentityRepository.class);
    private final SessionTokenGateway sessionTokenGateway = mock(SessionTokenGateway.class);
    private final com.zone.llmgateway.domain.repository.UsageStatRepository usageStats = mock(com.zone.llmgateway.domain.repository.UsageStatRepository.class);
    private final MemberAdminService service = new MemberAdminServiceImpl(memberRepository, teamRepository,
            teamMemberRepository, apiKeyRepository, loginIdentityRepository, sessionTokenGateway, usageStats);

    private Member member(long id, String username, String role, int status) {
        Member m = new Member();
        m.setId(id);
        m.setUsername(username);
        m.setName(username);
        m.setGlobalRole(role);
        m.setStatus(status);
        m.setSource(Member.SOURCE_LOCAL);
        return m;
    }

    private MemberUpsertReq upsert(String username, String name, String password, String phone, String email, String role) {
        MemberUpsertReq req = new MemberUpsertReq();
        req.setUsername(username);
        req.setName(name);
        req.setPassword(password);
        req.setPhone(phone);
        req.setEmail(email);
        req.setGlobalRole(role);
        return req;
    }

    // ===== create =====

    @Test
    void detail_carriesMonthUsageSummaryAndKeyRows() {
        Member m = member(7L, "alice", "MEMBER", 1);
        when(memberRepository.findById(7L)).thenReturn(m);
        com.zone.llmgateway.domain.entity.UsageStatDay row = new com.zone.llmgateway.domain.entity.UsageStatDay();
        row.setStatDate(java.time.LocalDate.now());
        row.setAppId(1L);
        row.setKeyId(9L);
        row.setOwnerMemberId(7L);
        row.setRequestCount(5);
        row.setSuccessCount(4);
        row.setTotalTokens(1200L);
        row.setCost(new java.math.BigDecimal("3.50"));
        when(usageStats.listByOwner(eq(7L), any(), any())).thenReturn(java.util.List.of(row));
        com.zone.llmgateway.domain.entity.ApiKey k = new com.zone.llmgateway.domain.entity.ApiKey();
        k.setId(9L);
        k.setName("ci-bot");
        k.setAppId(1L);
        k.setKeyPrefix("sk-llm-3fA912345678");
        k.setStatus(1);
        k.setQpmLimit(10);
        when(apiKeyRepository.pageForPortal(any())).thenReturn(
                new com.zone.llmgateway.domain.repository.PageResult<>(java.util.List.of(k), 1));
        IdReq detailReq = new IdReq();
        detailReq.setId(7L);
        com.zone.llmgateway.service.response.MemberDetailRes res = service.detail(detailReq);
        assertEquals(5, res.usageSummary().requestCount());
        assertEquals(0, res.usageSummary().cost().compareTo(new java.math.BigDecimal("3.50")));
        assertEquals("ci-bot", res.keys().get(0).keyName());
        assertEquals(1200L, res.keys().get(0).todayTokens());
        assertEquals(10, res.keys().get(0).qpmLimit());
    }

    @Test
    void create_validLocalMember_bcryptAndDefaults() {
        when(memberRepository.findByUsername("alice")).thenReturn(null);
        when(memberRepository.findByPhoneOrEmail("13800000001", null)).thenReturn(List.of());
        MemberRes res = service.create(upsert("alice", "爱丽丝", "passw0rd1", "13800000001", null, null));
        ArgumentCaptor<Member> cap = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).save(cap.capture());
        Member saved = cap.getValue();
        assertEquals(Member.ROLE_MEMBER, saved.getGlobalRole(), "缺省普通成员");
        assertEquals(Member.SOURCE_LOCAL, saved.getSource());
        assertTrue(new BCryptPasswordEncoder().matches("passw0rd1", saved.getPasswordHash()));
        assertEquals("alice", res.username());
    }

    @Test
    void create_duplicateUsername_conflict() {
        when(memberRepository.findByUsername("alice")).thenReturn(member(9L, "alice", Member.ROLE_MEMBER, 1));
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> service.create(upsert("alice", "重复", "passw0rd1", null, null, null)));
        assertEquals("BIZ-4005", ex.getError().getCode());
    }

    @Test
    void create_phoneOwnedByOther_conflict() {
        when(memberRepository.findByUsername("bob")).thenReturn(null);
        when(memberRepository.findByPhoneOrEmail("13800000001", null))
                .thenReturn(List.of(member(9L, "alice", Member.ROLE_MEMBER, 1)));
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> service.create(upsert("bob", "鲍勃", "passw0rd1", "13800000001", null, null)));
        assertEquals("BIZ-4005", ex.getError().getCode());
    }

    @Test
    void create_shortPassword_paramInvalid() {
        assertThrows(ZoneBusinessException.class,
                () -> service.create(upsert("alice", "爱丽丝", "short7", null, null, null)));
        verify(memberRepository, never()).save(any());
    }

    // ===== 最后平台管理员守卫（FR-010） =====

    @Test
    void disable_lastPlatformAdmin_rejected() {
        when(memberRepository.findById(1L)).thenReturn(member(1L, "admin", Member.ROLE_PLATFORM_ADMIN, 1));
        when(memberRepository.countEnabledPlatformAdmins()).thenReturn(1L);
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> service.status(new MemberStatusReq(1L, 0)));
        assertEquals("BIZ-7005", ex.getError().getCode());
        verify(apiKeyRepository, never()).disableAllOfMember(anyLong());
    }

    @Test
    void demote_lastPlatformAdmin_rejected() {
        when(memberRepository.findById(1L)).thenReturn(member(1L, "admin", Member.ROLE_PLATFORM_ADMIN, 1));
        when(memberRepository.countEnabledPlatformAdmins()).thenReturn(1L);
        MemberUpsertReq req = upsert(null, "管理员", null, null, null, Member.ROLE_MEMBER);
        req.setId(1L);
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class, () -> service.update(req));
        assertEquals("BIZ-7005", ex.getError().getCode());
    }

    // ===== 停用级联（FR-008/SC-003） =====

    @Test
    void disable_member_cascadesKeysAndSessions() {
        when(memberRepository.findById(7L)).thenReturn(member(7L, "alice", Member.ROLE_MEMBER, 1));
        service.status(statusReq(7L, 0));
        verify(memberRepository).update(any());
        verify(apiKeyRepository).disableAllOfMember(7L);
        verify(sessionTokenGateway).revokeAllForUser("7");
    }

    @Test
    void enable_member_doesNotRestoreKeys() {
        when(memberRepository.findById(7L)).thenReturn(member(7L, "alice", Member.ROLE_MEMBER, 0));
        service.status(statusReq(7L, 1));
        verify(apiKeyRepository, never()).disableAllOfMember(anyLong());
        verify(sessionTokenGateway, never()).revokeAllForUser(anyString());
    }

    // ===== 移交（FR-009） =====

    @Test
    void transferKeys_returnsCount_andValidatesReceiver() {
        when(memberRepository.findById(7L)).thenReturn(member(7L, "alice", Member.ROLE_MEMBER, 1));
        when(memberRepository.findById(8L)).thenReturn(member(8L, "bob", Member.ROLE_MEMBER, 1));
        when(apiKeyRepository.transferOwnership(7L, 8L)).thenReturn(3);
        var res = service.transferKeys(transferReq(7L, 8L));
        assertEquals(3, res.transferred());
    }

    @Test
    void transferKeys_disabledReceiver_rejected() {
        when(memberRepository.findById(7L)).thenReturn(member(7L, "alice", Member.ROLE_MEMBER, 1));
        when(memberRepository.findById(8L)).thenReturn(member(8L, "bob", Member.ROLE_MEMBER, 0));
        assertThrows(ZoneBusinessException.class, () -> service.transferKeys(new TransferKeysReq(7L, 8L)));
    }

    // ===== 重置密码（FR-011 配套；重置后吊销会话） =====

    @Test
    void resetPassword_withExplicit_updatesHashAndRevokes() {
        when(memberRepository.findById(7L)).thenReturn(member(7L, "alice", Member.ROLE_MEMBER, 1));
        service.resetPassword(resetReq(7L, "newpass99"));
        ArgumentCaptor<Member> cap = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).update(cap.capture());
        assertTrue(new BCryptPasswordEncoder().matches("newpass99", cap.getValue().getPasswordHash()));
        verify(sessionTokenGateway).revokeAllForUser("7");
    }

    @Test
    void resetPassword_generated_returnsPlaintextOnce() {
        when(memberRepository.findById(7L)).thenReturn(member(7L, "alice", Member.ROLE_MEMBER, 1));
        ResetPasswordRes res = service.resetPassword(resetReq(7L, null));
        assertNotNull(res.generatedPassword());
        assertFalse(res.generatedPassword().isBlank());
        ArgumentCaptor<Member> cap = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).update(cap.capture());
        assertTrue(new BCryptPasswordEncoder().matches(res.generatedPassword(), cap.getValue().getPasswordHash()));
    }

    // ===== 本人改密 =====

    @Test
    void changePassword_wrongOld_rejected() {
        Member m = member(7L, "alice", Member.ROLE_MEMBER, 1);
        m.setPasswordHash(new BCryptPasswordEncoder().encode("oldpass99"));
        when(memberRepository.findById(7L)).thenReturn(m);
        assertThrows(ZoneBusinessException.class,
                () -> service.changePassword(7L, changeReq("wrongpass", "newpass99")));
        verify(memberRepository, never()).update(any());
    }

    @Test
    void changePassword_ok_updatesAndRevokesOtherSessions() {
        Member m = member(7L, "alice", Member.ROLE_MEMBER, 1);
        m.setPasswordHash(new BCryptPasswordEncoder().encode("oldpass99"));
        when(memberRepository.findById(7L)).thenReturn(m);
        service.changePassword(7L, changeReq("oldpass99", "newpass99"));
        verify(sessionTokenGateway).revokeAllForUser("7");
    }

    // ===== 团队全量重设（FR-004） =====

    @Test
    void setTeams_replacesMemberships() {
        when(memberRepository.findById(7L)).thenReturn(member(7L, "alice", Member.ROLE_MEMBER, 1));
        when(teamRepository.findById(1L)).thenReturn(teamOf(1L, "default"));
        when(teamRepository.findById(2L)).thenReturn(teamOf(2L, "t2"));
        MemberTeamsReq req = new MemberTeamsReq();
        req.setId(7L);
        req.setMemberships(List.of(new MemberTeamsReq.Membership(1L, "MEMBER"), new MemberTeamsReq.Membership(2L, "TEAM_ADMIN")));
        service.teams(req);
        ArgumentCaptor<List<TeamMember>> cap = ArgumentCaptor.forClass(List.class);
        verify(teamMemberRepository).replaceForMember(eq(7L), cap.capture());
        assertEquals(2, cap.getValue().size());
        assertEquals("TEAM_ADMIN", cap.getValue().get(1).getTeamRole());
    }

    // ===== 登录身份绑定/解绑（FR-033） =====

    @Test
    void bindIdentity_localSource_rejected() {
        when(memberRepository.findById(7L)).thenReturn(member(7L, "alice", Member.ROLE_MEMBER, 1));
        assertThrows(ZoneBusinessException.class,
                () -> service.bindIdentity(7L, Member.SOURCE_LOCAL, "ou_x", null));
    }

    @Test
    void unbindIdentity_delegates() {
        when(memberRepository.findById(7L)).thenReturn(member(7L, "alice", Member.ROLE_MEMBER, 1));
        when(loginIdentityRepository.listByMember(7L)).thenReturn(java.util.List.of(identity(42L)));
        service.unbindIdentity(7L, 42L);
        verify(loginIdentityRepository).deleteById(42L);
    }

    private com.zone.llmgateway.domain.entity.LoginIdentity identity(long id) {
        com.zone.llmgateway.domain.entity.LoginIdentity i = new com.zone.llmgateway.domain.entity.LoginIdentity();
        i.setId(id);
        i.setMemberId(7L);
        i.setSource(Member.SOURCE_FEISHU);
        i.setExternalId("ou_x");
        return i;
    }

    private MemberStatusReq statusReq(long id, int status) {
        MemberStatusReq req = new MemberStatusReq();
        req.setId(id);
        req.setStatus(status);
        return req;
    }

    private TransferKeysReq transferReq(long from, long to) {
        TransferKeysReq req = new TransferKeysReq();
        req.setFromMemberId(from);
        req.setToMemberId(to);
        return req;
    }

    private ResetPasswordReq resetReq(long id, String newPassword) {
        ResetPasswordReq req = new ResetPasswordReq();
        req.setId(id);
        req.setNewPassword(newPassword);
        return req;
    }

    private ChangePasswordReq changeReq(String oldPassword, String newPassword) {
        ChangePasswordReq req = new ChangePasswordReq();
        req.setOldPassword(oldPassword);
        req.setNewPassword(newPassword);
        return req;
    }

    private Team teamOf(long id, String code) {
        Team t = new Team();
        t.setId(id);
        t.setCode(code);
        t.setName(code);
        t.setStatus(1);
        return t;
    }
}
