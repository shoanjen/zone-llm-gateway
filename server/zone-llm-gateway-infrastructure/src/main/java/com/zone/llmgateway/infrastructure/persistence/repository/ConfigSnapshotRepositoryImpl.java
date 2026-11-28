package com.zone.llmgateway.infrastructure.persistence.repository;

import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Model;
import com.zone.llmgateway.domain.entity.Provider;
import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.domain.gateway.UpstreamRegistry;
import com.zone.llmgateway.domain.repository.GatewayConfigRepository;
import com.zone.llmgateway.domain.valueobject.ChannelView;
import com.zone.llmgateway.domain.valueobject.ConfigSnapshot;
import com.zone.llmgateway.domain.valueobject.RouteView;
import com.zone.llmgateway.domain.valueobject.TargetRef;
import com.zone.llmgateway.infrastructure.gateway.CredentialResolver;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwChannelDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwRouteDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwRouteTargetDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.*;
import com.zone.llmgateway.infrastructure.persistence.translator.*;
import com.zone.middleware.common.util.JsonUtil;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.*;

/**
 * 网关配置快照仓储实现（FR-07 热生效）：Caffeine 5s TTL 兜底 + admin 写操作主动失效。
 * 快照 = 渠道（含凭据解引用与生效状态）+ 模型 + 路由候选链 + 应用，输出领域 VO。
 * 构建口径与旧 ConfigCache.build() 完全一致（行为保持）。
 */
@Service
@RequiredArgsConstructor
public class ConfigSnapshotRepositoryImpl implements GatewayConfigRepository {

    /**
     * 生效状态：1 启用 0 禁用 2 待配置
     */
    public static final int STATUS_ENABLED = 1;
    public static final int STATUS_DISABLED = 0;
    public static final int STATUS_UNCONFIGURED = 2;
    private final GwChannelMapper channelMapper;
    private final GwModelMapper modelMapper;
    private final GwRouteMapper routeMapper;
    private final GwRouteTargetMapper routeTargetMapper;
    private final GwAppMapper appMapper;
    private final GwProviderMapper providerMapper;
    private final CredentialResolver credentialResolver;
    private final UpstreamRegistry upstreamRegistry;
    private final Cache<String, SnapshotHolder> cache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofSeconds(5))
            .maximumSize(4)
            .build();

    @Override
    public ConfigSnapshot snapshot() {
        return cache.get("snapshot", k -> new SnapshotHolder(build())).getSnapshot();
    }

    /**
     * admin 写操作后主动失效（5s TTL 兜底热更新）。
     */
    @Override
    public void invalidate() {
        cache.invalidateAll();
    }

    private ConfigSnapshot build() {
        Map<String, Provider> providers = new HashMap<>();
        for (var p : providerMapper.selectList(null)) {
            providers.put(p.getCode(), GwProviderTranslator.toEntity(p));
        }

        Map<Long, ChannelView> channels = new HashMap<>();
        for (GwChannelDO ch : channelMapper.selectList(null)) {
            int status = ch.getStatus() == null ? STATUS_DISABLED : ch.getStatus();
            String apiKey = null;
            JSONObject mockCfg = null;
            if (status == STATUS_ENABLED) {
                Provider prov = providers.get(ch.getProvider());
                if (prov == null || upstreamRegistry.get(prov.getAdapter()).isEmpty()) {
                    status = STATUS_UNCONFIGURED; // 未知厂商/适配器未注册视同待配置
                } else if ("mock".equals(prov.getAdapter())) {
                    mockCfg = ch.getExtra() == null ? new JSONObject() : JsonUtil.fromJson(ch.getExtra(), JSONObject.class);
                } else {
                    CredentialResolver.Resolved resolved = credentialResolver.resolve(
                            ch.getCredentialMode(), ch.getCredentialRef(), ch.getCredentialCipher());
                    if (resolved.status() == CredentialResolver.Status.OK) {
                        apiKey = resolved.apiKey();
                    } else {
                        status = STATUS_UNCONFIGURED;
                    }
                }
            }
            channels.put(ch.getId(), new ChannelView(GwChannelTranslator.toEntity(ch), apiKey, status, mockCfg));
        }

        Map<Long, Model> models = new HashMap<>();
        for (var m : modelMapper.selectList(null)) {
            models.put(m.getId(), GwModelTranslator.toEntity(m));
        }

        List<RouteView> routes = new ArrayList<>();
        Map<String, RouteView> byAlias = new HashMap<>();
        for (GwRouteDO route : routeMapper.selectList(null)) {
            if (route.getStatus() == null || route.getStatus() != 1) {
                continue;
            }
            List<TargetRef> targets = routeTargetMapper.selectList(new LambdaQueryWrapper<GwRouteTargetDO>()
                            .eq(GwRouteTargetDO::getRouteId, route.getId())
                            .eq(GwRouteTargetDO::getEnabled, 1))
                    .stream()
                    .filter(t -> models.containsKey(t.getModelId()) && channels.containsKey(t.getChannelId()))
                    .sorted(Comparator.comparingInt(GwRouteTargetDO::getPriority))
                    .map(t -> new TargetRef(GwRouteTargetTranslator.toEntity(t),
                            models.get(t.getModelId()), channels.get(t.getChannelId())))
                    .toList();
            Route routeEntity = GwRouteTranslator.toEntity(route);
            RouteView info = new RouteView(routeEntity, targets);
            routes.add(info);
            byAlias.put(routeEntity.getAlias(), info);
        }

        Map<Long, RouteView> byId = new HashMap<>();
        for (RouteView info : routes) {
            byId.put(info.route().getId(), info);
        }

        Map<Long, App> apps = new HashMap<>();
        for (var a : appMapper.selectList(null)) {
            apps.put(a.getId(), GwAppTranslator.toEntity(a));
        }
        return new ConfigSnapshot(channels, models, byAlias, byId, apps, providers, routes);
    }

    /**
     * 承载构建时间戳的快照持有者（builtAt 语义保持）。
     */
    @Getter
    private static class SnapshotHolder {
        private final ConfigSnapshot snapshot;
        private final long builtAt = System.currentTimeMillis();

        SnapshotHolder(ConfigSnapshot snapshot) {
            this.snapshot = snapshot;
        }
    }
}
