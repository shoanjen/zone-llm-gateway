package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.entity.IdentitySource;
import com.zone.llmgateway.domain.entity.LoginIdentity;
import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.entity.SyncRun;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.gateway.IdentityAuthProvider;
import com.zone.llmgateway.domain.gateway.SessionTokenGateway;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.domain.repository.IdentitySourceRepository;
import com.zone.llmgateway.domain.repository.LoginIdentityRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.SyncRunRepository;
import com.zone.llmgateway.domain.repository.TeamMemberRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.service.response.SyncRunRes;
import com.zone.llmgateway.service.service.impl.DirectorySyncServiceImpl;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 通讯录同步用例测试（US6/T054）：部门→团队 upsert/成员入队/离职停用级联/本地成员不动/失败数据不变。
 */
class DirectorySyncServiceImplTest {

    private final IdentitySourceRepository identitySourceRepository = mock(IdentitySourceRepository.class);
    private final TeamRepository teamRepository = mock(TeamRepository.class);
    private final TeamMemberRepository teamMemberRepository = mock(TeamMemberRepository.class);
    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final LoginIdentityRepository loginIdentityRepository = mock(LoginIdentityRepository.class);
    private final ApiKeyRepository apiKeyRepository = mock(ApiKeyRepository.class);
    private final SessionTokenGateway sessionTokenGateway = mock(SessionTokenGateway.class);
    private final SyncRunRepository syncRunRepository = mock(SyncRunRepository.class);

    private IdentityAuthProvider stubProvider() {
        return new IdentityAuthProvider() {
            @Override public String source() { return "FEISHU"; }
            @Override public void ping() { }
            @Override public ExternalIdentity exchangeIdentity(String code, String redirectUri) {
                return new ExternalIdentity("ou_x", null, null, null, null);
            }
            @Override public List<DirectoryDept> listDepartments() {
                return List.of(new DirectoryDept("d1", "平台部", null), new DirectoryDept("d2", "数据部", null));
            }
            @Override public List<DirectoryUser> listUsers(String deptExternalId) {
                return List.of(
                        new DirectoryUser("u_alice", "un_a", "13800000001", "alice@corp.dev", "爱丽丝", List.of("d1")),
                        new DirectoryUser("u_bob", "un_b", null, null, "鲍勃", List.of("d1", "d2")));
            }
        };
    }

    private DirectorySyncServiceImpl service() {
        return new DirectorySyncServiceImpl(identitySourceRepository, List.of(stubProvider()),
                teamRepository, teamMemberRepository, memberRepository, loginIdentityRepository,
                apiKeyRepository, sessionTokenGateway, syncRunRepository,
                new com.zone.llmgateway.service.converter.SyncRunConverter());
    }

    private IdentitySource stubEnabledSource() {
        IdentitySource s = new IdentitySource();
        s.setType("FEISHU");
        s.setEnabled(1);
        s.setCredentialCipher("cipher");
        s.setSyncIntervalMinutes(30);
        when(identitySourceRepository.findByType("FEISHU")).thenReturn(s);
        // 模拟 MyBatis-Plus save 自增 id 回写（生产路径成员 id 非空）
        long[] seq = {100L};
        doAnswer(inv -> {
            Member m = inv.getArgument(0);
            m.setId(seq[0]++);
            return null;
        }).when(memberRepository).save(any(Member.class));
        return s;
    }

    @Test
    void sync_departmentsUpsertIntoTeams() {
        stubEnabledSource();
        when(teamRepository.allBySourceAndExternalId("FEISHU", "d1")).thenReturn(null);
        when(teamRepository.allBySourceAndExternalId("FEISHU", "d2")).thenReturn(null);
        SyncRunRes res = service().sync("FEISHU", true);
        assertEquals(SyncRun.STATUS_OK, res.status());
        assertEquals(2, res.deptAdded());
        verify(identitySourceRepository).updateLastSyncAt(org.mockito.ArgumentMatchers.eq("FEISHU"), any());
        verify(sessionTokenGateway, never()).revokeAllForUser(any());
    }

    @Test
    void sync_newMember_createdWithSyncSource() {
        stubEnabledSource();
        when(teamRepository.allBySourceAndExternalId(any(), any())).thenReturn(team(1L, "d1"));
        when(teamRepository.listBySource("FEISHU")).thenReturn(List.of());
        SyncRunRes res = service().sync("FEISHU", true);
        assertEquals(2, res.memberAdded());
        ArgumentCaptor<Member> cap = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository, times(2)).save(cap.capture());
        for (Member saved : cap.getAllValues()) {
            assertEquals(Member.SOURCE_SYNC, saved.getSource(), "新建成员来源应为 SYNC（平台在登录身份上）");
        }
    }

    @Test
    void sync_departedMember_disabledWithKeys() {
        stubEnabledSource();
        // 既有登录身份 u_gone 不在通讯录
        LoginIdentity gone = new LoginIdentity();
        gone.setMemberId(9L);
        gone.setSource("FEISHU");
        gone.setExternalId("u_gone");
        when(loginIdentityRepository.listBySource("FEISHU")).thenReturn(List.of(gone));
        Member departed = member(9L, "gone", 1);
        when(memberRepository.findById(9L)).thenReturn(departed);
        when(loginIdentityRepository.listByMember(9L)).thenReturn(List.of(gone));
        when(apiKeyRepository.countByOwner(9L)).thenReturn(2L);
        // 通讯录只有 u_alice/u_bob（stubProvider）
        when(teamRepository.allBySourceAndExternalId(any(), any())).thenReturn(team(1L, "d1"));
        when(teamRepository.listBySource("FEISHU")).thenReturn(List.of());
        SyncRunRes res = service().sync("FEISHU", true);
        assertEquals(1, res.memberDisabled());
        assertEquals(2, res.keysDisabled());
        ArgumentCaptor<Member> cap = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).update(cap.capture());
        assertEquals(Integer.valueOf(0), cap.getValue().getStatus());
        verify(apiKeyRepository).disableAllOfMember(9L);
        verify(sessionTokenGateway).revokeAllForUser("9");
    }

    @Test
    void syncDueSources_triggersOnlyDueEnabledSources() {
        stubEnabledSource();
        IdentitySource fresh = new IdentitySource();
        fresh.setType("WECOM");
        fresh.setEnabled(1);
        fresh.setCredentialCipher("c");
        fresh.setSyncIntervalMinutes(60);
        fresh.setLastSyncAt(java.time.LocalDateTime.now()); // 刚同步过：未到期
        IdentitySource off = new IdentitySource();
        off.setType("DINGTALK");
        off.setEnabled(0); // 停用：跳过
        IdentitySource feishu = stubEnabledSource();
        when(identitySourceRepository.findAll()).thenReturn(List.of(feishu, fresh, off));
        when(teamRepository.listBySource("FEISHU")).thenReturn(List.of());
        var res = service().syncDueSources();
        // 只有 FEISHU（无 lastSyncAt=立即到期）触发
        assertEquals(1, res.size());
        assertEquals("FEISHU", res.get(0).sourceType());
        assertEquals(SyncRun.TRIGGER_SCHEDULED, res.get(0).triggerType());
    }

    @Test
    void sync_providerFailure_dataUntouched() {
        when(identitySourceRepository.findByType("FEISHU")).thenReturn(enabledSource());
        DirectorySyncServiceImpl failing = new DirectorySyncServiceImpl(identitySourceRepository,
                List.of(new IdentityAuthProvider() {
                    @Override public String source() { return "FEISHU"; }
                    @Override public void ping() { throw new IllegalStateException("网络不可达"); }
                    @Override public ExternalIdentity exchangeIdentity(String code, String redirectUri) { return null; }
                    @Override public List<DirectoryDept> listDepartments() { return List.of(); }
                    @Override public List<DirectoryUser> listUsers(String deptExternalId) { return List.of(); }
                }),
                teamRepository, teamMemberRepository, memberRepository, loginIdentityRepository,
                apiKeyRepository, sessionTokenGateway, syncRunRepository,
                new com.zone.llmgateway.service.converter.SyncRunConverter());
        SyncRunRes res = failing.sync("FEISHU", true);
        assertEquals(SyncRun.STATUS_FAILED, res.status());
        verify(teamRepository, never()).save(any());
        verify(memberRepository, never()).save(any());
    }

    private IdentitySource enabledSource() {
        IdentitySource s = new IdentitySource();
        s.setType("FEISHU");
        s.setEnabled(1);
        s.setCredentialCipher("c");
        return s;
    }

    private Team team(long id, String externalId) {
        Team t = new Team();
        t.setId(id);
        t.setCode("FEISHU_" + externalId);
        t.setName("团队" + externalId);
        t.setStatus(1);
        t.setSource("FEISHU");
        t.setExternalId(externalId);
        return t;
    }

    private Member member(long id, String username, int status) {
        Member m = new Member();
        m.setId(id);
        m.setUsername(username);
        m.setGlobalRole(Member.ROLE_MEMBER);
        m.setStatus(status);
        m.setSource(Member.SOURCE_SYNC);
        return m;
    }
}
