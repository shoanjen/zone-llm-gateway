package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.domain.entity.RouteTarget;
import com.zone.llmgateway.domain.repository.*;
import com.zone.llmgateway.service.manager.AuditContext;
import com.zone.llmgateway.service.request.RoutePageReq;
import com.zone.llmgateway.service.request.RouteTargetsReq;
import com.zone.llmgateway.service.request.RouteUpsertReq;
import com.zone.llmgateway.service.service.impl.RouteAdminServiceImpl;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 路由管理用例（add-route-name spec）：创建缺省兜底 alias、update 可改名且 alias 不可改、refCount 合计、keyword 透传。
 */
class RouteAdminServiceTest {

    private final RouteRepository routeRepository = mock(RouteRepository.class);
    private final AppRepository appRepository = mock(AppRepository.class);
    private final ApiKeyRepository apiKeyRepository = mock(ApiKeyRepository.class);
    private final RouteAdminService svc = new RouteAdminServiceImpl(routeRepository, appRepository,
            apiKeyRepository, mock(AuditContext.class),
            mock(org.springframework.context.ApplicationEventPublisher.class),
            TxTestSupport.passthrough(), new com.zone.llmgateway.service.converter.RouteConverter());

    @Test
    void create_blankName_shouldFallbackToAlias() {
        RouteUpsertReq req = new RouteUpsertReq();
        req.setAlias("glm-4-flash");
        when(routeRepository.existsByAlias(anyString())).thenReturn(false);
        when(routeRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        var saved = svc.create(req);
        assertEquals("glm-4-flash", saved.name(), "name 缺省应兜底为 alias");
        org.mockito.ArgumentCaptor<com.zone.llmgateway.domain.entity.Route> saveCap =
                org.mockito.ArgumentCaptor.forClass(com.zone.llmgateway.domain.entity.Route.class);
        verify(routeRepository).save(saveCap.capture());
    }

    @Test
    void create_withName_shouldTrimAndKeep() {
        RouteUpsertReq req = new RouteUpsertReq();
        req.setAlias("glm-4-flash");
        req.setName(" 文本主力链 ");
        when(routeRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        var saved = svc.create(req);
        assertEquals("文本主力链", saved.name());
    }

    @Test
    void update_shouldRename_butAliasImmutable() {
        Route old = new Route();
        old.setId(1L);
        old.setAlias("glm-4-flash");
        old.setName("旧名");
        old.setStatus(1);
        Route patched = new Route();
        patched.setId(1L);
        patched.setAlias("glm-4-flash");
        patched.setName("智能客服主链");
        patched.setStatus(1);
        when(routeRepository.requireById(1L)).thenReturn(old, patched);
        RouteUpsertReq req = new RouteUpsertReq();
        req.setId(1L);
        req.setName("智能客服主链");
        var result = svc.update(req);
        assertEquals("智能客服主链", result.name());
        ArgumentCaptor<Route> cap = ArgumentCaptor.forClass(Route.class);
        verify(routeRepository).updateById(cap.capture());
        assertNull(cap.getValue().getAlias(), "alias 不可改（改别名=新路由）");
    }

    @Test
    void page_shouldEchoRefCount_andPassKeyword() {
        Route r = new Route();
        r.setId(100L);
        r.setAlias("test");
        r.setName("链路A");
        r.setRemark("备注");
        r.setStatus(1);
        RoutePageReq pq = new RoutePageReq();
        pq.setPage(1);
        pq.setSize(20);
        pq.setKeyword("链路");
        when(routeRepository.page(eq(new PageQuery(1L, 20L, "链路")))).thenReturn(new PageResult<>(List.of(r), 1));
        when(routeRepository.targetsOf(100L)).thenReturn(List.of());
        when(routeRepository.countAppRefs(100L)).thenReturn(2L);
        when(routeRepository.countKeyRefs(100L)).thenReturn(3L);

        var result = svc.page(pq);
        assertEquals(1, result.total());
        assertEquals(5L, result.records().get(0).refCount(), "refCount = 应用默认引用数 + Key 绑定数");
    }

    @Test
    void saveTargets_shouldReplaceTargets() {
        Route old = new Route();
        old.setId(1L);
        old.setAlias("test");
        old.setStatus(1);
        when(routeRepository.requireById(1L)).thenReturn(old);
        RouteTarget t = new RouteTarget();
        t.setChannelId(1L);
        t.setModelId(11L);
        RouteTargetsReq targetsReq = new RouteTargetsReq();
        targetsReq.setRouteId(1L);
        when(routeRepository.replaceTargets(eq(1L), any())).thenReturn(List.of(t));
        var saved = svc.saveTargets(targetsReq);
        assertEquals(1, saved.size());
    }
}
