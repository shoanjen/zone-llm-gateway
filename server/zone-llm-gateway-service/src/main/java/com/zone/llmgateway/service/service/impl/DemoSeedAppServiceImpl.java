package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.repository.ProviderRepository;
import com.zone.llmgateway.service.request.AppUpsertReq;
import com.zone.llmgateway.service.request.ChannelUpsertReq;
import com.zone.llmgateway.service.request.ModelUpsertReq;
import com.zone.llmgateway.service.request.ProviderReq;
import com.zone.llmgateway.service.request.RouteTargetsReq;
import com.zone.llmgateway.service.request.RouteUpsertReq;
import com.zone.llmgateway.service.service.AppAdminService;
import com.zone.llmgateway.service.service.ChannelAdminService;
import com.zone.llmgateway.service.service.DemoSeedAppService;
import com.zone.llmgateway.service.service.ProviderAdminService;
import com.zone.llmgateway.service.service.RouteAdminService;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.function.Supplier;

/**
 * 演示数据导入实现：幂等锚点=厂商编码 demo-mock；创建顺序 厂商→渠道→模型→路由→候选→应用，
 * 全部经既有管理应用服务（校验/副作用与手工创建一致），不直接插库。
 */
@Service
@RequiredArgsConstructor
public class DemoSeedAppServiceImpl implements DemoSeedAppService {

    /** 幂等锚点：该厂商编码存在即视为演示数据已导入。 */
    static final String PROVIDER_CODE = "demo-mock";
    static final String CHANNEL_CODE = "demo-channel";
    static final String MODEL_NAME = "demo-chat";
    static final String ROUTE_ALIAS = "demo-chat";
    static final String APP_CODE = "demo-app";
    /** mock 上游节奏（毫秒/帧），慢于人眼可读、快于流式断连探测窗口。 */
    static final String CHANNEL_EXTRA = "{\"chunkIntervalMs\":120,\"totalTokens\":60,\"failRate\":0.0}";

    private final ProviderRepository providerRepository;
    private final ProviderAdminService providerAdminService;
    private final ChannelAdminService channelAdminService;
    private final RouteAdminService routeAdminService;
    private final AppAdminService appAdminService;

    @Override
    public boolean importDemo() {
        return guard("importDemo", () -> doImportDemo());
    }

    private boolean doImportDemo() {
        if (providerRepository.existsByCode(PROVIDER_CODE)) {
            ZoneLog.info("DemoSeedAppService", "importDemo", "演示数据已存在（厂商 {}），跳过导入", PROVIDER_CODE);
            return false;
        }
        ProviderReq provider = new ProviderReq();
        provider.setCode(PROVIDER_CODE);
        provider.setDisplayName("演示 Mock 厂商");
        provider.setAdapter("mock");
        provider.setStatus(1);
        Long providerId = providerAdminService.create(provider).id();
        ZoneLog.info("DemoSeedAppService", "importDemo", "演示厂商已创建: {} (id={})", PROVIDER_CODE, providerId);

        ChannelUpsertReq channel = new ChannelUpsertReq();
        channel.setCode(CHANNEL_CODE);
        channel.setName("演示渠道");
        channel.setProvider(PROVIDER_CODE);
        channel.setTimeoutMs(60000);
        channel.setCredentialMode("NONE");
        channel.setStatus(1);
        channel.setExtra(CHANNEL_EXTRA);
        Long channelId = channelAdminService.create(channel).id();

        ModelUpsertReq model = new ModelUpsertReq();
        model.setChannelId(channelId);
        model.setModelName(MODEL_NAME);
        model.setCapability("chat");
        model.setStatus(1);
        Long modelId = channelAdminService.createModel(model).id();

        RouteUpsertReq route = new RouteUpsertReq();
        route.setAlias(ROUTE_ALIAS);
        route.setName("演示路由");
        route.setMaxFailover(3);
        route.setStatus(1);
        Long routeId = routeAdminService.create(route).id();

        RouteTargetsReq targets = new RouteTargetsReq();
        targets.setRouteId(routeId);
        RouteTargetsReq.TargetItem item = new RouteTargetsReq.TargetItem();
        item.setChannelId(channelId);
        item.setModelId(modelId);
        item.setPriority(100);
        item.setWeight(100);
        item.setDegraded(false);
        targets.setTargets(List.of(item));
        routeAdminService.saveTargets(targets);

        AppUpsertReq app = new AppUpsertReq();
        app.setAppCode(APP_CODE);
        app.setName("演示应用");
        app.setStatus(1);
        appAdminService.create(app);

        ZoneLog.info("DemoSeedAppService", "importDemo",
                "演示数据已导入：渠道 {}（id={}）/模型 {}（id={}）/路由 {}（id={}）/应用 {}",
                CHANNEL_CODE, channelId, MODEL_NAME, modelId, ROUTE_ALIAS, routeId, APP_CODE);
        return true;
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（全局 advice SYS-9999 兜底；禁吞破坏状态一致性）。 */
    private <T> T guard(String method, Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e, e.getMessage());
            throw e;
        }
    }
}
