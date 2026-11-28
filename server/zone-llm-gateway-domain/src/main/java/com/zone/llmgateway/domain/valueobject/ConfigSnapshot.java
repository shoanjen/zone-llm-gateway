package com.zone.llmgateway.domain.valueobject;

import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Model;
import com.zone.llmgateway.domain.entity.Provider;

import java.util.List;
import java.util.Map;

/**
 * 网关配置快照（FR-07 热生效的领域视图）：基础设施从 DB 构建并解引用凭据后提供，
 * 领域层只读。字段语义与旧 ConfigCache.Snapshot 一一对应（行为保持）。
 */
public record ConfigSnapshot(
        Map<Long, ChannelView> channels,
        Map<Long, Model> models,
        Map<String, RouteView> routesByAlias,
        /** 启用路由按 id 索引（供应用默认/Key 绑定解析） */
        Map<Long, RouteView> routesById,
        Map<Long, App> apps,
        /** 上游厂商主数据（code → 记录），供适配器解析 */
        Map<String, Provider> providers,
        List<RouteView> allRoutes
) {

    public long builtAt() {
        return System.currentTimeMillis();
    }
}
