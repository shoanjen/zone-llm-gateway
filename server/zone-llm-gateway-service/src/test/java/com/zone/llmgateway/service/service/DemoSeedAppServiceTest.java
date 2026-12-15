package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.repository.ProviderRepository;
import com.zone.llmgateway.service.request.AppUpsertReq;
import com.zone.llmgateway.service.request.ChannelUpsertReq;
import com.zone.llmgateway.service.request.ProviderReq;
import com.zone.llmgateway.service.request.RouteTargetsReq;
import com.zone.llmgateway.service.request.RouteUpsertReq;
import com.zone.llmgateway.service.response.ChannelRes;
import com.zone.llmgateway.service.response.ModelRes;
import com.zone.llmgateway.service.response.ProviderRes;
import com.zone.llmgateway.service.response.RouteRes;
import com.zone.llmgateway.service.service.impl.DemoSeedAppServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 演示数据导入用例测试：幂等（demo-mock 已存在整体跳过）/ 创建顺序（厂商→渠道→模型→路由→候选→应用）/ 演示值精确性。
 */
class DemoSeedAppServiceTest {

    private final ProviderRepository providerRepository = mock(ProviderRepository.class);
    private final ProviderAdminService providerAdminService = mock(ProviderAdminService.class);
    private final ChannelAdminService channelAdminService = mock(ChannelAdminService.class);
    private final RouteAdminService routeAdminService = mock(RouteAdminService.class);
    private final AppAdminService appAdminService = mock(AppAdminService.class);
    private final DemoSeedAppService service = new DemoSeedAppServiceImpl(
            providerRepository, providerAdminService, channelAdminService, routeAdminService, appAdminService);

    @BeforeEach
    void stubCreated() {
        when(providerAdminService.create(any())).thenReturn(
                new ProviderRes(1L, "demo-mock", "演示 Mock 厂商", "mock", null, null, 1, true, null, null, null));
        when(channelAdminService.create(any())).thenReturn(
                new ChannelRes(7L, "demo-channel", "演示渠道", "demo-mock", null, null, null, null, null, null, null, null, null, 0L));
        when(channelAdminService.createModel(any())).thenReturn(
                new ModelRes(8L, 7L, "demo-chat", "chat", null, null, null, 1, true, null));
        when(routeAdminService.create(any())).thenReturn(
                new RouteRes(9L, "demo-chat", "演示路由", 3, 1, null, null, 0L));
    }

    @Test
    void existingDemoProvider_shouldSkipEntirely() {
        when(providerRepository.existsByCode("demo-mock")).thenReturn(true);
        assertFalse(service.importDemo());
        verifyNoInteractions(providerAdminService, channelAdminService, routeAdminService, appAdminService);
    }

    @Test
    void freshInstall_shouldCreateChainInOrder() {
        when(providerRepository.existsByCode("demo-mock")).thenReturn(false);
        assertTrue(service.importDemo());
        InOrder order = inOrder(providerAdminService, channelAdminService, routeAdminService, appAdminService);
        order.verify(providerAdminService).create(any(ProviderReq.class));
        order.verify(channelAdminService).create(any(ChannelUpsertReq.class));
        order.verify(channelAdminService).createModel(any());
        order.verify(routeAdminService).create(any(RouteUpsertReq.class));
        order.verify(routeAdminService).saveTargets(argThat(req -> req.getTargets().get(0).getChannelId() == 7L
                && req.getTargets().get(0).getModelId() == 8L));
        order.verify(appAdminService).create(any(AppUpsertReq.class));
    }

    @Test
    void freshInstall_shouldCarryExactDemoValues() {
        when(providerRepository.existsByCode("demo-mock")).thenReturn(false);
        service.importDemo();
        ArgumentCaptor<ProviderReq> provider = ArgumentCaptor.forClass(ProviderReq.class);
        verify(providerAdminService).create(provider.capture());
        assertEquals("demo-mock", provider.getValue().getCode());
        assertEquals("演示 Mock 厂商", provider.getValue().getDisplayName());
        assertEquals("mock", provider.getValue().getAdapter());
        assertEquals(Integer.valueOf(1), provider.getValue().getStatus());
        ArgumentCaptor<ChannelUpsertReq> channel = ArgumentCaptor.forClass(ChannelUpsertReq.class);
        verify(channelAdminService).create(channel.capture());
        assertEquals("demo-channel", channel.getValue().getCode());
        assertEquals("demo-mock", channel.getValue().getProvider());
        assertEquals("NONE", channel.getValue().getCredentialMode());
        assertEquals(Integer.valueOf(60000), channel.getValue().getTimeoutMs());
        assertTrue(channel.getValue().getExtra().contains("\"chunkIntervalMs\":120"), "extra 缺 mock 节奏参数: " + channel.getValue().getExtra());
        ArgumentCaptor<RouteTargetsReq> targets = ArgumentCaptor.forClass(RouteTargetsReq.class);
        verify(routeAdminService).saveTargets(targets.capture());
        assertEquals(1, targets.getValue().getTargets().size());
        assertEquals(Integer.valueOf(100), targets.getValue().getTargets().get(0).getPriority());
        ArgumentCaptor<AppUpsertReq> app = ArgumentCaptor.forClass(AppUpsertReq.class);
        verify(appAdminService).create(app.capture());
        assertEquals("demo-app", app.getValue().getAppCode());
        assertEquals("演示应用", app.getValue().getName());
        assertEquals(Integer.valueOf(1), app.getValue().getStatus());
    }
}
