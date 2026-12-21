package com.zone.llmgateway.service.service;

import com.zone.llmgateway.common.util.AesGcm;
import com.zone.llmgateway.domain.entity.IdentitySource;
import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.entity.TeamMember;
import com.zone.llmgateway.domain.gateway.SessionTokenGateway;
import com.zone.llmgateway.domain.repository.IdentitySourceRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.TeamMemberRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.service.request.IdentitySourceSaveReq;
import com.zone.llmgateway.service.request.SetupAdminReq;
import com.zone.llmgateway.service.request.SetupIdentitySourceReq;
import com.zone.llmgateway.service.response.LoginRes;
import com.zone.llmgateway.service.response.SetupStatusRes;
import com.zone.llmgateway.service.service.impl.IdentitySourceAdminServiceImpl;
import com.zone.llmgateway.service.service.impl.SetupAppServiceImpl;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.security.SecureRandom;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 初始化向导与身份源配置用例测试（批 2 US4/T039-T040）：零成员守卫 BIZ-7007 /
 * 向导建超管+默认团队+签发会话 / 身份源 upsert（凭据 AES-GCM 密文）+ 凭据留空保持 / LOCAL 拒绝 /
 * 探测无适配器不可用 BIZ-7004 / status 反映初始化态（FR-018~FR-022，research D7/D11）。
 */
class SetupAndIdentitySourceTest {

    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final TeamRepository teamRepository = mock(TeamRepository.class);
    private final TeamMemberRepository teamMemberRepository = mock(TeamMemberRepository.class);
    private final SessionTokenGateway sessionTokenGateway = mock(SessionTokenGateway.class);
    private final IdentitySourceRepository identitySourceRepository = mock(IdentitySourceRepository.class);

    private SetupAppServiceImpl setupService() {
        return new SetupAppServiceImpl(memberRepository, teamRepository, teamMemberRepository,
                sessionTokenGateway, identitySourceService());
    }

    private IdentitySourceAdminServiceImpl identitySourceService() {
        return new IdentitySourceAdminServiceImpl(identitySourceRepository, List.of(feishuStub()));
    }

    /** ping 打通的 stub 适配器（US6 前无真实三家实现；同时覆盖 provider-map 注入路径）。 */
    private com.zone.llmgateway.domain.gateway.IdentityAuthProvider feishuStub() {
        return new com.zone.llmgateway.domain.gateway.IdentityAuthProvider() {
            @Override public String source() { return "FEISHU"; }
            @Override public void ping() { }
            @Override public ExternalIdentity exchangeIdentity(String code, String redirectUri) {
                return new ExternalIdentity("ou_x", null, null, null, null);
            }
            @Override public List<DirectoryDept> listDepartments() { return List.of(); }
            @Override public List<DirectoryUser> listUsers(String deptExternalId) { return List.of(); }
        };
    }

    @AfterEach
    void reset() {
        // 无 ThreadLocal 依赖；占位保持对称
    }

    // ===== SetupAppService =====

    @Test
    void status_freshInstall_notInitialized() {
        when(memberRepository.count()).thenReturn(0L);
        SetupStatusRes res = setupService().status();
        assertFalse(res.initialized());
        assertTrue(res.identitySourcesEnabled().isEmpty());
    }

    @Test
    void status_existingInstall_initialized() {
        when(memberRepository.count()).thenReturn(1L);
        when(identitySourceRepository.findAll()).thenReturn(List.of());
        assertTrue(setupService().status().initialized());
    }

    @Test
    void admin_whenNoMembers_createsPlatformAdminTeamAndSession() {
        when(memberRepository.count()).thenReturn(0L);
        when(teamRepository.findByCode("default")).thenReturn(null);
        when(sessionTokenGateway.issue(any(), any(), any())).thenReturn("tok-1");
        LoginRes res = setupService().admin(adminReq("admin", "passw0rd1", "管理员"));
        assertEquals("tok-1", res.token());
        ArgumentCaptor<Member> mc = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).save(mc.capture());
        assertEquals("PLATFORM_ADMIN", mc.getValue().getGlobalRole());
        verify(teamRepository).save(any());
        verify(teamMemberRepository).save(any());
    }

    @Test
    void admin_whenMembersExist_setupUnavailable() {
        when(memberRepository.count()).thenReturn(2L);
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> setupService().admin(adminReq("hack", "passw0rd1", null)));
        assertEquals("BIZ-7007", ex.getError().getCode());
        verify(memberRepository, never()).save(any());
    }

    @Test
    void identitySource_whenMembersExist_noOperator_unavailable() {
        when(memberRepository.count()).thenReturn(2L);
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> setupService().identitySource(wizardReq(), null));
        assertEquals("BIZ-7007", ex.getError().getCode());
        verify(memberRepository, never()).save(any());
    }

    @Test
    void identitySource_whenMembersExist_platformAdminSession_allowed() {
        // 向导两步流：第一步建号签发 token，第二步携带平台管理员会话 → 放行（research D11 粒度修正）
        inMemorySourceRepo();
        when(memberRepository.count()).thenReturn(1L);
        var res = setupService().identitySource(wizardReq(),
                new com.zone.llmgateway.domain.valueobject.AdminSession("1", "wizadmin", "PLATFORM_ADMIN"));
        assertTrue(res.enabled());
    }

    @Test
    void identitySource_whenMembersExist_memberSession_unavailable() {
        when(memberRepository.count()).thenReturn(1L);
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> setupService().identitySource(wizardReq(),
                        new com.zone.llmgateway.domain.valueobject.AdminSession("9", "bob", "MEMBER")));
        assertEquals("BIZ-7007", ex.getError().getCode());
    }

    @Test
    void identitySource_saveThenStatus_flow() {
        inMemorySourceRepo();
        when(memberRepository.count()).thenReturn(0L);
        var res = setupService().identitySource(wizardReq(), null);
        assertTrue(res.enabled());
        assertEquals("FEISHU", res.type());
    }

    // ===== IdentitySourceAdminService =====

    /** 内存假仓储：save 后 findByType 可回读（save→test 流的语义闭环）。 */
    private void inMemorySourceRepo() {
        java.util.Map<String, IdentitySource> store = new java.util.HashMap<>();
        when(identitySourceRepository.findByType(org.mockito.ArgumentMatchers.any())).thenAnswer(inv -> store.get((String) inv.getArgument(0)));
        org.mockito.Mockito.doAnswer(inv -> {
            IdentitySource s = inv.getArgument(0);
            if (s.getId() == null) {
                s.setId((long) (store.size() + 1));
            }
            store.put(s.getType(), s);
            return 1;
        }).when(identitySourceRepository).save(any());
        when(identitySourceRepository.findAll()).thenAnswer(inv -> List.copyOf(store.values()));
    }

    @Test
    void save_newSource_encryptsCredential() {
        inMemorySourceRepo();
        IdentitySourceAdminServiceImpl svc = identitySourceService();
        svc.save(saveReq());
        ArgumentCaptor<IdentitySource> cap = ArgumentCaptor.forClass(IdentitySource.class);
        verify(identitySourceRepository).save(cap.capture());
        IdentitySource saved = cap.getValue();
        // 密文可解密回原文（AES-GCM，dev 兜底密钥）
        String plain = AesGcm.decrypt(saved.getCredentialCipher(),
                AesGcm.resolveMasterKey(System.getenv(AesGcm.MASTER_KEY_ENV)));
        assertTrue(plain.contains("cli_a"));
        assertNotEquals("cli_a", saved.getCredentialCipher(), "凭据不得明文落库");
    }

    @Test
    void save_existing_nullCredentialKeepsOld() {
        IdentitySource existing = new IdentitySource();
        existing.setId(3L);
        existing.setType("FEISHU");
        existing.setEnabled(0);
        existing.setCredentialCipher("old-cipher");
        when(identitySourceRepository.findByType("FEISHU")).thenReturn(existing);
        IdentitySourceSaveReq req = new IdentitySourceSaveReq();
        req.setType("FEISHU");
        req.setSyncIntervalMinutes(30);
        identitySourceService().save(req);
        ArgumentCaptor<IdentitySource> cap = ArgumentCaptor.forClass(IdentitySource.class);
        verify(identitySourceRepository).save(cap.capture());
        assertEquals("old-cipher", cap.getValue().getCredentialCipher(), "credential 缺省保持现值");
        assertEquals(30, cap.getValue().getSyncIntervalMinutes());
    }

    @Test
    void save_localType_rejected() {
        IdentitySourceSaveReq req = new IdentitySourceSaveReq();
        req.setType("LOCAL");
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> identitySourceService().save(req));
        assertEquals("BIZ-4001", ex.getError().getCode());
    }

    @Test
    void test_withoutProvider_unavailable() {
        var res = identitySourceService().test("FEISHU");
        assertFalse(res.ok());
        // 无适配器（US6 落地三家实现）：BIZ-7004 语义
        assertEquals("BIZ-7004", res.code());
    }

    @Test
    void page_masksCredential() {
        IdentitySource s = new IdentitySource();
        s.setId(1L);
        s.setType("FEISHU");
        s.setEnabled(1);
        s.setCredentialCipher("cipher-x");
        when(identitySourceRepository.findAll()).thenReturn(List.of(s));
        var rows = identitySourceService().page();
        assertEquals(1, rows.size());
        assertEquals("••••", rows.get(0).credentialMasked());
        assertTrue(rows.get(0).configured());
    }

    // ===== 辅助 =====

    private SetupAdminReq adminReq(String username, String password, String name) {
        SetupAdminReq req = new SetupAdminReq();
        req.setUsername(username);
        req.setPassword(password);
        req.setName(name);
        return req;
    }

    private SetupIdentitySourceReq wizardReq() {
        SetupIdentitySourceReq req = new SetupIdentitySourceReq();
        req.setType("FEISHU");
        req.setCredential(java.util.Map.of("appKey", "cli_a", "appSecret", "sec_x"));
        return req;
    }

    private IdentitySourceSaveReq saveReq() {
        IdentitySourceSaveReq req = new IdentitySourceSaveReq();
        req.setType("FEISHU");
        Map<String, String> credential = new java.util.HashMap<>();
        credential.put("appKey", "cli_a");
        credential.put("appSecret", "sec_x");
        req.setCredential(credential);
        req.setEnabled(true);
        return req;
    }
}
