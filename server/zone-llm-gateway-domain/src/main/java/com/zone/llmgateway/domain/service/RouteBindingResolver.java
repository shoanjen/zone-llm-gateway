package com.zone.llmgateway.domain.service;

import com.zone.llmgateway.domain.valueobject.ConfigSnapshot;
import com.zone.llmgateway.domain.valueobject.RouteView;

import java.util.Map;

/**
 * 路由绑定解析器（route-app-binding spec R3）：纯函数实现，便于单测。
 * 三层优先级：Key 绑定 → 应用默认 → 全局 alias 匹配 → NONE（调用方抛 model_not_found）。
 * 「覆写+兜底」语义：绑定/默认链命中请求 alias 直接使用；未命中回落全局匹配；
 * 全局也无命中时以绑定/默认链兜底（fallbackUsed=true，日志记录请求 model 原值）。
 */
public final class RouteBindingResolver {

    private RouteBindingResolver() {
    }

    /**
     * @param alias             请求的模型别名（body.model）
     * @param apiKeyRouteId     API Key 绑定的路由 id（可空）
     * @param appDefaultRouteId 应用默认路由 id（可空）
     */
    public static Resolution resolve(ConfigSnapshot snapshot, String alias,
                                     Long apiKeyRouteId, Long appDefaultRouteId) {
        // 绑定候选：停用/删除的路由不在 routesById 中 → 天然降级到下一层
        RouteView candidate = null;
        Source candidateSource = Source.NONE;
        if (apiKeyRouteId != null) {
            candidate = snapshot.routesById().get(apiKeyRouteId);
            candidateSource = Source.KEY;
        }
        if (candidate == null && appDefaultRouteId != null) {
            candidate = snapshot.routesById().get(appDefaultRouteId);
            candidateSource = Source.APP;
        }

        // 1) 绑定/默认链命中请求 alias：直接使用（绑定优先于全局同 alias 路由）
        if (candidate != null && candidate.route().getAlias().equals(alias)) {
            return new Resolution(candidate, candidateSource, false);
        }
        // 2) 未命中：回落全局 alias 匹配（现状行为）
        Map<String, RouteView> byAlias = snapshot.routesByAlias();
        if (byAlias.containsKey(alias)) {
            return new Resolution(byAlias.get(alias), Source.GLOBAL, false);
        }
        // 3) 全局无命中：绑定/默认链兜底（请求 model 原样记录）
        if (candidate != null) {
            return new Resolution(candidate, candidateSource, true);
        }
        // 4) 无绑定且全局未命中
        return Resolution.NONE;
    }

    /**
     * 解析来源（落平台 access 行 attrs.routeSource）。
     */
    public enum Source {KEY, APP, GLOBAL, NONE}

    /**
     * 解析结果：route 为 null 且 source=NONE 表示 model_not_found。
     */
    public record Resolution(RouteView route, Source source, boolean fallbackUsed) {
        public static final Resolution NONE = new Resolution(null, Source.NONE, false);
    }
}
