package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.domain.gateway.CredentialGateway;
import com.zone.llmgateway.domain.repository.*;
import com.zone.llmgateway.service.manager.AuditContext;
import com.zone.llmgateway.service.request.*;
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
    private final AppAdminService svc = new AppAdminServiceImpl(appRepository, apiKeyRepository,
            routeRepository, credentialGateway, mock(AuditContext.class),
            mock(org.springframework.context.ApplicationEventPublisher.class),
            TxTestSupport.passthrough(), new com.zone.llmgateway.service.converter.AppConverter(),
            new com.zone.llmgateway.service.converter.ApiKeyConverter());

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
        when(routeRepository.page(any(PageQuery.class)))
                .thenReturn(new PageResult<>(List.of(route), 1));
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
    void issueKey_withNameAndRoute_shouldPersistBinding() {
        KeyIssueReq req = new KeyIssueReq();
        req.setAppId(1L);
        req.setName("客服机器人-生产");
        req.setOwner("小王");
        req.setRouteId(2L);
        var out = svc.issueKey(req);
        assertEquals("客服机器人-生产", out.name());
        assertEquals(2L, out.routeId());
        ArgumentCaptor<ApiKey> cap = ArgumentCaptor.forClass(ApiKey.class);
        verify(apiKeyRepository).save(cap.capture());
        assertEquals(2L, cap.getValue().getRouteId(), "签发时路由覆盖应随 key 一起插入");
        assertTrue(out.plaintext() != null && out.plaintext().startsWith("sk-llm-"));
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
    void issueKey_withoutRoute_shouldFollowAppDefault() {
        KeyIssueReq bare = new KeyIssueReq();
        bare.setAppId(1L);
        var out = svc.issueKey(bare);
        assertEquals("default", out.name(), "未传名兜底 default（兼容旧调用）");
        assertNull(out.routeId(), "未绑路由应返回 null（跟随应用默认）");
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
    void setKeyOwner_alreadySet_shouldReject() {
        ApiKey key = new ApiKey();
        key.setId(7L);
        key.setOwner("小王");
        when(apiKeyRepository.requireById(7L)).thenReturn(key);
        KeyOwnerReq ownerReq = new KeyOwnerReq();
        ownerReq.setKeyId(7L);
        ownerReq.setOwner("小李");
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> svc.setKeyOwner(ownerReq));
        assertTrue(ex.getMessage().contains("不可修改"));
        assertEquals("BIZ-4005", ex.getError().getCode());
        verify(apiKeyRepository, never()).backfillOwner(anyLong(), any());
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
}
