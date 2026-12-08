package com.zone.llmgateway.infrastructure.config;

import com.zone.llmgateway.domain.service.MeterWindow;
import com.zone.llmgateway.domain.valueobject.ChannelView;
import com.zone.llmgateway.domain.valueobject.ConfigSnapshot;
import com.zone.llmgateway.infrastructure.gateway.CredentialResolver;
import com.zone.llmgateway.infrastructure.gateway.LlmUpstreamRegistry;
import com.zone.llmgateway.infrastructure.gateway.MockUpstream;
import com.zone.llmgateway.infrastructure.gateway.ZhipuUpstream;
import com.zone.llmgateway.infrastructure.persistence.dataobject.*;
import com.zone.llmgateway.infrastructure.persistence.mapper.*;
import com.zone.llmgateway.infrastructure.persistence.repository.ConfigSnapshotRepositoryImpl;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 配置快照仓储（状态机/热更新数据源）单元面。
 * （原 AlertAndConfigSnapshotTest：告警评估器三测随 AlertEvaluator 退役，
 * 错误率/配额预警归宿平台 Grafana。）
 */
class ConfigSnapshotTest {

    @Test
    void configSnapshot_shouldResolveStatusAndIndexRoutes() {
        GwChannelMapper channelMapper = mock(GwChannelMapper.class);
        GwModelMapper modelMapper = mock(GwModelMapper.class);
        GwRouteMapper routeMapper = mock(GwRouteMapper.class);
        GwRouteTargetMapper targetMapper = mock(GwRouteTargetMapper.class);
        GwAppMapper appMapper = mock(GwAppMapper.class);
        GwProviderMapper providerMapper = mock(GwProviderMapper.class);
        CredentialResolver resolver = mock(CredentialResolver.class);
        LlmUpstreamRegistry registry = new LlmUpstreamRegistry(List.of(new MockUpstream(), new ZhipuUpstream()));
        ConfigSnapshotRepositoryImpl cache = new ConfigSnapshotRepositoryImpl(channelMapper, modelMapper,
                routeMapper, targetMapper, appMapper, providerMapper,
                resolver, registry);

        GwProviderDO provZhipu = new GwProviderDO();
        provZhipu.setCode("zhipu");
        provZhipu.setDisplayName("智谱");
        provZhipu.setAdapter("zhipu");
        provZhipu.setStatus(1);
        GwProviderDO provMock = new GwProviderDO();
        provMock.setCode("mock");
        provMock.setDisplayName("Mock 模拟");
        provMock.setAdapter("mock");
        provMock.setStatus(1);
        when(providerMapper.selectList(null)).thenReturn(List.of(provZhipu, provMock));

        GwChannelDO envMissing = new GwChannelDO();
        envMissing.setId(1L);
        envMissing.setCode("zhipu-01");
        envMissing.setProvider("zhipu");
        envMissing.setCredentialMode("ENV_REF");
        envMissing.setCredentialRef("NOPE");
        envMissing.setStatus(1);
        GwChannelDO mockCh = new GwChannelDO();
        mockCh.setId(2L);
        mockCh.setCode("mock-01");
        mockCh.setProvider("mock");
        mockCh.setCredentialMode("NONE");
        mockCh.setStatus(1);
        mockCh.setExtra("{\"chunkIntervalMs\":80}");
        when(channelMapper.selectList(null)).thenReturn(List.of(envMissing, mockCh));
        when(resolver.resolve(eq("ENV_REF"), eq("NOPE"), any()))
                .thenReturn(CredentialResolver.Resolved.unconfigured("missing"));

        GwModelDO m = new GwModelDO();
        m.setId(11L);
        m.setChannelId(2L);
        m.setModelName("mock-chat");
        m.setStatus(1);
        when(modelMapper.selectList(null)).thenReturn(List.of(m));

        GwRouteDO route = new GwRouteDO();
        route.setId(100L);
        route.setAlias("test");
        route.setMaxFailover(2);
        route.setStatus(1);
        when(routeMapper.selectList(null)).thenReturn(List.of(route));
        GwRouteTargetDO t = new GwRouteTargetDO();
        t.setRouteId(100L);
        t.setChannelId(2L);
        t.setModelId(11L);
        t.setPriority(100);
        t.setWeight(100);
        t.setDegraded(0);
        t.setEnabled(1);
        when(targetMapper.selectList(any())).thenReturn(List.of(t));

        GwAppDO app = new GwAppDO();
        app.setId(1L);
        app.setAppCode("playground");
        app.setStatus(1);
        when(appMapper.selectList(null)).thenReturn(List.of(app));

        ConfigSnapshot snap = cache.snapshot();
        assertEquals(ChannelView.STATUS_UNCONFIGURED, snap.channels().get(1L).effectiveStatus(), "凭据缺失 → 待配置");
        assertEquals(ChannelView.STATUS_ENABLED, snap.channels().get(2L).effectiveStatus());
        assertEquals(80, snap.channels().get(2L).mockConfig().getIntValue("chunkIntervalMs"));
        assertEquals("test", snap.routesByAlias().get("test").route().getAlias());
        assertEquals(1, snap.routesByAlias().get("test").targets().size());
        assertEquals("playground", snap.apps().get(1L).getAppCode());
    }
}
