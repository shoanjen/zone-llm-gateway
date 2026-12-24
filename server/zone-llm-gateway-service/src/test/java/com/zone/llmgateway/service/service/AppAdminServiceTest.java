package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.domain.gateway.CredentialGateway;
import com.zone.llmgateway.domain.repository.*;
import com.zone.llmgateway.service.request.*;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.AppRes;
import com.zone.llmgateway.service.service.impl.AppAdminServiceImpl;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * 应用与密钥管理用例（route-app-binding / key-owner-identity spec）：绑定校验/回显/签发/归属人不可改。
 */
class AppAdminServiceTest {

    private final AppRepository appRepository = mock(AppRepository.class);
    private final ApiKeyRepository apiKeyRepository = mock(ApiKeyRepository.class);
    private final RouteRepository routeRepository = mock(RouteRepository.class);
    private final CredentialGateway credentialGateway = mock(CredentialGateway.class);
    private final com.zone.llmgateway.domain.repository.TeamRepository teamRepository = mock(com.zone.llmgateway.domain.repository.TeamRepository.class);
    private final com.zone.llmgateway.domain.repository.MemberRepository memberRepository = mock(com.zone.llmgateway.domain.repository.MemberRepository.class);
    private final AppAdminService svc = new AppAdminServiceImpl(appRepository, apiKeyRepository,
            routeRepository, teamRepository, memberRepository, credentialGateway,             mock(org.springframework.context.ApplicationEventPublisher.class),
            TxTestSupport.passthrough(), new com.zone.llmgateway.service.converter.AppConverter(),
            new com.zone.llmgateway.service.converter.ApiKeyConverter(),
            mock(com.zone.llmgateway.service.manager.KeyIssuer.class),
            mock(com.zone.llmgateway.service.service.ApprovalService.class));

    private App app;
    private Route route;

    @BeforeEach
    void setUp() {
        app = new App();
        app.setId(1L);
        app.setAppCode("demo");
        app.setName("演示应用");
        app.setStatus(1);
        route = new Route();
        route.setId(2L);
        route.setAlias("glm-4-flash");
        route.setName("智谱链路");
        route.setStatus(1);
        when(appRepository.requireById(1L)).thenReturn(app);
        when(routeRepository.findByIds(any())).thenReturn(List.of(route));
        when(routeRepository.requireById(2L)).thenReturn(route);
    }

    private void stubRoute(long id, Integer status) {
        Route r = new Route();
        r.setId(id);
        r.setAlias("r-" + id);
        r.setStatus(status);
        when(routeRepository.requireById(id)).thenReturn(r);
    }

    @Test
    void setDefaultRoute_ok() {
        App updated = new App();
        updated.setId(1L);
        updated.setAppCode("demo");
        updated.setStatus(1);
        updated.setDefaultRouteId(2L);
        when(appRepository.requireById(1L)).thenReturn(app, updated);
        AppDefaultRouteReq req = new AppDefaultRouteReq();
        req.setId(1L);
        req.setRouteId(2L);
        var result = svc.setDefaultRoute(req);
        assertEquals(2L, result.defaultRouteId());
        verify(appRepository).setDefaultRoute(1L, 2L);
    }

    @Test
    void setDefaultRoute_unknownRoute_shouldReject() {
        when(routeRepository.requireById(99L)).thenThrow(new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "路由不存在"));
        AppDefaultRouteReq bad = new AppDefaultRouteReq();
        bad.setId(1L);
        bad.setRouteId(99L);
        assertThrows(ZoneBusinessException.class, () -> svc.setDefaultRoute(bad));
    }

    @Test
    void setDefaultRoute_disabledRoute_shouldReject() {
        stubRoute(3L, 0);
        AppDefaultRouteReq dis = new AppDefaultRouteReq();
        dis.setId(1L);
        dis.setRouteId(3L);
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> svc.setDefaultRoute(dis));
        assertTrue(ex.getMessage().contains("route not found"));
        assertEquals("BIZ-7001", ex.getError().getCode());
    }

    @Test
    void clearDefaultRoute_nullRouteId_shouldSetNull() {
        AppDefaultRouteReq clear = new AppDefaultRouteReq();
        clear.setId(1L);
        svc.setDefaultRoute(clear);
        verify(appRepository).setDefaultRoute(1L, null);
    }

    @Test
    void setKeyLimit_shouldPersistAndRejectNonPositive() {
        ApiKey key = new ApiKey();
        key.setId(7L);
        key.setAppId(1L);
        when(apiKeyRepository.requireById(7L)).thenReturn(key);
        com.zone.llmgateway.service.request.KeyLimitReq req = new com.zone.llmgateway.service.request.KeyLimitReq();
        req.setId(7L);
        req.setQpmLimit(10);
        req.setConcurrencyLimit(2);
        svc.setKeyLimit(req);
        org.mockito.Mockito.verify(apiKeyRepository).setLimits(7L, 10, 2, null);
        req.setQpmLimit(0);
        com.zone.middleware.common.exception.ZoneBusinessException e = assertThrows(
                com.zone.middleware.common.exception.ZoneBusinessException.class, () -> svc.setKeyLimit(req));
        assertEquals("BIZ-7009", e.getError().getCode());
    }

    @Test
    void setKeyRoute_ok_andClear() {
        ApiKey key = new ApiKey();
        key.setId(7L);
        key.setAppId(1L);
        when(apiKeyRepository.requireById(7L)).thenReturn(key);
        KeyRouteReq bind = new KeyRouteReq();
        bind.setKeyId(7L);
        bind.setRouteId(2L);
        svc.setKeyRoute(bind);
        verify(apiKeyRepository).setRouteOverride(7L, 2L);
        KeyRouteReq clear = new KeyRouteReq();
        clear.setKeyId(7L);
        svc.setKeyRoute(clear);
        verify(apiKeyRepository).setRouteOverride(7L, null);
    }

    @Test
    void setKeyRoute_unknownKey_shouldReject() {
        when(apiKeyRepository.requireById(99L)).thenThrow(new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "密钥不存在"));
        KeyRouteReq bad = new KeyRouteReq();
        bad.setKeyId(99L);
        bad.setRouteId(2L);
        assertThrows(ZoneBusinessException.class, () -> svc.setKeyRoute(bad));
    }

    @Test
    void appsPage_shouldEchoDefaultRouteAlias() {
        AppPageReq pq = new AppPageReq();
        when(appRepository.page(new PageQuery(pq.getPage(), pq.getSize(), pq.getKeyword()))).thenReturn(new PageResult<>(List.of(app), 1));
        app.setDefaultRouteId(2L);
        when(apiKeyRepository.countByApp()).thenReturn(Map.of(1L, 3L));
        var result = svc.page(pq);
        assertEquals("glm-4-flash", result.records().get(0).defaultRouteAlias());
        assertEquals("智谱链路", result.records().get(0).defaultRouteName());
        assertEquals(3L, result.records().get(0).keyCount());
    }

    @Test
    void keys_shouldEchoRouteAlias_orFollowApp() {
        ApiKey bound = new ApiKey();
        bound.setId(7L);
        bound.setAppId(1L);
        bound.setRouteId(2L);
        bound.setStatus(1);
        ApiKey unbound = new ApiKey();
        unbound.setId(8L);
        unbound.setAppId(1L);
        unbound.setStatus(1);
        KeyPageReq kq = new KeyPageReq();
        kq.setAppId(1L);
        when(apiKeyRepository.pageByApp(new ApiKeyRepository.KeyPageQuery(1L, kq.getPage(), kq.getSize(), kq.getKeyword(), kq.getStatus())))
                .thenReturn(new PageResult<>(List.of(bound, unbound), 2));
        var result = svc.keys(kq);
        assertEquals(2L, result.total());
        assertEquals("glm-4-flash", result.records().get(0).routeAlias());
        assertNull(result.records().get(1).routeAlias(), "未绑定 Key 的 routeAlias 应为 null（跟随应用）");
    }

    @Test
    void page_shouldResolveRouteNamesBeyondAnyFixedCap() {
        // 600/601 号路由模拟超 500 条后的路由：按本页引用 id 批量解析，全量 page(1,500) 路径退役
        App a1 = new App(); a1.setId(61L); a1.setAppCode("cap-a"); a1.setName("A"); a1.setStatus(1); a1.setDefaultRouteId(600L);
        App a2 = new App(); a2.setId(62L); a2.setAppCode("cap-b"); a2.setName("B"); a2.setStatus(1); a2.setDefaultRouteId(601L);
        Route r600 = new Route(); r600.setId(600L); r600.setAlias("cap-600-alias"); r600.setName("cap-600"); r600.setStatus(1);
        Route r601 = new Route(); r601.setId(601L); r601.setAlias("cap-601-alias"); r601.setName("cap-601"); r601.setStatus(1);
        when(routeRepository.findByIds(argThat(ids -> ids != null && ids.containsAll(List.of(600L, 601L)))))
                .thenReturn(List.of(r600, r601));
        when(appRepository.page(any(PageQuery.class))).thenReturn(new PageResult<>(List.of(a1, a2), 2));
        when(apiKeyRepository.countByApp()).thenReturn(Map.of());
        PageRes<AppRes> res = svc.page(new AppPageReq());
        assertEquals("cap-600", res.records().get(0).defaultRouteName());
        assertEquals("cap-601", res.records().get(1).defaultRouteName());
        verify(routeRepository, never()).page(any(PageQuery.class));
    }

    @Test
    void issueKey_withNameAndRoute_shouldPersistBinding() {
        KeyIssueReq req = new KeyIssueReq();
        req.setAppId(1L);
        req.setName("客服机器人-生产");
        req.setOwner("小王");
        req.setRouteId(2L);
        var issuer = (com.zone.llmgateway.service.manager.KeyIssuer) org.springframework.test.util.ReflectionTestUtils
                .getField(svc, "keyIssuer");
        org.mockito.Mockito.when(issuer.issue(anyLong(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new com.zone.llmgateway.service.response.KeyIssuedRes(9L, "客服机器人-生产", 2L, "sk-llm-abc", "sk-llm-abc…xyz", null));
        var out = svc.issueKey(req);
        assertEquals("ISSUED", out.mode(), "门槛关=即时模式");
        assertEquals("sk-llm-abc", out.key().plaintext());
        org.mockito.Mockito.verify(issuer).issue(eq(1L), eq("客服机器人-生产"), any(), eq(2L), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void issueKey_gateOpen_shouldReturnRequestMode_withoutIssuing() {
        app.setApprovalKeyIssue(1);
        com.zone.llmgateway.service.request.KeyIssueReq req = new com.zone.llmgateway.service.request.KeyIssueReq();
        req.setAppId(1L);
        req.setName("gated");
        var approval = (com.zone.llmgateway.service.service.ApprovalService) org.springframework.test.util.ReflectionTestUtils
                .getField(svc, "approvalService");
        org.mockito.Mockito.when(approval.submitKeyIssue(any(), anyLong()))
                .thenReturn(new com.zone.llmgateway.service.response.ApprovalRowRes(55L, "KEY_ISSUE", 1L, "x", 1L, 7L, "爱丽丝",
                        "PENDING", false, java.util.Map.of("name", "gated"), null, null, null, null, null));
        var out = svc.issueKey(req);
        assertEquals("REQUEST", out.mode());
        assertEquals(55L, out.requestId());
    }

    @Test
    void issueKey_unknownRoute_shouldReject() {
        when(routeRepository.requireById(99L)).thenThrow(new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "路由不存在"));
        KeyIssueReq bad = new KeyIssueReq();
        bad.setAppId(1L);
        bad.setName("n");
        bad.setRouteId(99L);
        assertThrows(ZoneBusinessException.class, () -> svc.issueKey(bad));
    }

    @Test
    void issueKey_withoutRoute_shouldDelegateDefaultsToIssuer() {
        KeyIssueReq bare = new KeyIssueReq();
        bare.setAppId(1L);
        var issuer = (com.zone.llmgateway.service.manager.KeyIssuer) org.springframework.test.util.ReflectionTestUtils
                .getField(svc, "keyIssuer");
        org.mockito.Mockito.when(issuer.issue(anyLong(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new com.zone.llmgateway.service.response.KeyIssuedRes(9L, "default", null, "sk-llm-abc", "sk-llm-abc…xyz", null));
        var out = svc.issueKey(bare);
        assertEquals("ISSUED", out.mode());
        org.mockito.Mockito.verify(issuer).issue(eq(1L), any(), any(), eq(null), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void issueKey_ownerOver64_shouldReject() {
        KeyIssueReq longOwner = new KeyIssueReq();
        longOwner.setAppId(1L);
        longOwner.setName("n");
        longOwner.setOwner("x".repeat(65));
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class, () -> svc.issueKey(longOwner));
        assertEquals("BIZ-4001", ex.getError().getCode(), "实体规则异常在应用层翻译为参数错误");
    }

    @Test
    void setKeyOwner_transfersToExistingMember() {
        var key = apiKey();
        when(apiKeyRepository.requireById(5L)).thenReturn(key);
        var member = new com.zone.llmgateway.domain.entity.Member();
        member.setId(7L);
        member.setUsername("alice");
        when(memberRepository.findById(7L)).thenReturn(member);
        svc.setKeyOwner(ownerReq("5", "7"));
        org.mockito.Mockito.verify(apiKeyRepository).updateOwnerMember(5L, 7L);
    }

    @Test
    void setKeyOwner_unknownMember_notFound() {
        when(apiKeyRepository.requireById(5L)).thenReturn(apiKey());
        when(memberRepository.findById(99L)).thenReturn(null);
        var e = assertThrows(ZoneBusinessException.class, () -> svc.setKeyOwner(ownerReq("5", "99")));
        assertEquals("BIZ-4004", e.getError().getCode());
    }

    @Test
    void setKeyStatus_shouldInvalidateCredential() {
        ApiKey key = new ApiKey();
        key.setId(7L);
        key.setKeyHash("h");
        key.setStatus(1);
        when(apiKeyRepository.requireById(7L)).thenReturn(key);
        KeyStatusReq st = new KeyStatusReq();
        st.setKeyId(7L);
        st.setStatus(0);
        svc.setKeyStatus(st);
        verify(apiKeyRepository).setStatus(7L, 0);
        verify(credentialGateway).invalidate("h"); // 禁用即时生效
    }

    @Test
    void issueKey_systemPath_createsSystemAttribution() {
        com.zone.llmgateway.service.manager.ActorContextHolder.clear();
        when(appRepository.requireById(1L)).thenReturn(app);
        var req = new com.zone.llmgateway.service.request.KeyIssueReq();
        req.setAppId(1L);
        req.setName("k1");
        svc.issueKey(req);
        var issuer = (com.zone.llmgateway.service.manager.KeyIssuer) org.springframework.test.util.ReflectionTestUtils.getField(svc, "keyIssuer");
        org.mockito.Mockito.verify(issuer).issue(eq(1L), eq("k1"), any(), any(), any(), any(), any(), any(),
                org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(), eq("system"));
    }

    @Test
    void issueKey_asPlatformAdmin_attributesRealMember() {
        com.zone.llmgateway.service.manager.ActorContextHolder.set(new com.zone.llmgateway.domain.valueobject.ActorContext(
                7L, "alice", "PLATFORM_ADMIN", java.util.List.of()));
        try {
            when(appRepository.requireById(1L)).thenReturn(app);
            var req = new com.zone.llmgateway.service.request.KeyIssueReq();
            req.setAppId(1L);
            req.setName("k2");
            svc.issueKey(req);
            var issuer = (com.zone.llmgateway.service.manager.KeyIssuer) org.springframework.test.util.ReflectionTestUtils.getField(svc, "keyIssuer");
            org.mockito.Mockito.verify(issuer).issue(eq(1L), eq("k2"), any(), any(), any(), any(), any(), any(),
                    eq(7L), eq(7L), eq("alice"));
        } finally {
            com.zone.llmgateway.service.manager.ActorContextHolder.clear();
        }
    }

    @Test
    void create_outOfTeamScope_teamAdminRejected() {
        com.zone.llmgateway.service.manager.ActorContextHolder.set(new com.zone.llmgateway.domain.valueobject.ActorContext(
                9L, "ta", "MEMBER", java.util.List.of(2L)));
        try {
            var req = new com.zone.llmgateway.service.request.AppUpsertReq();
            req.setAppCode("ta-app");
            req.setName("越权项目");
            var e = assertThrows(ZoneBusinessException.class, () -> svc.create(req));
            assertEquals("BIZ-4003", e.getError().getCode());
        } finally {
            com.zone.llmgateway.service.manager.ActorContextHolder.clear();
        }
    }

    private ApiKey apiKey() {
        ApiKey k = new ApiKey();
        k.setId(5L);
        k.setAppId(1L);
        k.setName("k");
        k.setKeyPrefix("p");
        k.setSalt("s");
        k.setKeyHash("h");
        k.setStatus(1);
        return k;
    }

    private com.zone.llmgateway.service.request.KeyOwnerReq ownerReq(String keyId, String owner) {
        var req = new com.zone.llmgateway.service.request.KeyOwnerReq();
        req.setKeyId(Long.parseLong(keyId));
        req.setOwner(owner);
        return req;
    }
}
