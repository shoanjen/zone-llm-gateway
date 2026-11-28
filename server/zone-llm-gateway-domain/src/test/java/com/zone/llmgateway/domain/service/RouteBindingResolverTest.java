package com.zone.llmgateway.domain.service;

import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.domain.valueobject.ConfigSnapshot;
import com.zone.llmgateway.domain.valueobject.RouteView;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 路由绑定解析（route-app-binding spec R3）：三层优先级与「覆写+兜底」语义全场景。
 * 覆盖 spec 场景：绑定命中/不一致回落全局/全局无命中兜底/双空回落现状/绑定停用降级/Key 优先于应用默认。
 * 断言语义与旧 core RouteBindingResolverTest 一致（类型换为领域快照）。
 */
class RouteBindingResolverTest {

    /**
     * 构造一条启用路由（id/alias），空候选链即可（解析层不消费 targets）。
     */
    private static RouteView route(long id, String alias) {
        Route r = new Route();
        r.setId(id);
        r.setAlias(alias);
        r.setMaxFailover(3);
        r.setStatus(1);
        return new RouteView(r, List.of());
    }

    /**
     * Snapshot：byAlias 显式传（可含与绑定同 alias 的其他全局路由）；byId 由 allRoutes 自动生成。
     */
    private static ConfigSnapshot snapshot(Map<String, RouteView> byAlias, List<RouteView> all) {
        var byId = new HashMap<Long, RouteView>();
        for (RouteView v : all) {
            byId.put(v.route().getId(), v);
        }
        return new ConfigSnapshot(Map.of(), Map.of(), byAlias, byId, Map.of(), Map.of(), all);
    }

    @Test
    void bindingHit_ownAlias_usesKeyRoute_evenWhenGlobalSameAliasExists() {
        // 绑定链 RA(alias=r-a, id=1) 优先于全局同 alias 的 RG(id=9)
        RouteView ra = route(1, "r-a");
        RouteView rg = route(9, "r-a");
        ConfigSnapshot snap = snapshot(new HashMap<>(Map.of("r-a", rg)), List.of(ra));
        var res = RouteBindingResolver.resolve(snap, "r-a", 1L, null);
        assertEquals(1L, res.route().route().getId());
        assertEquals(RouteBindingResolver.Source.KEY, res.source());
        assertTrue(!res.fallbackUsed());
    }

    @Test
    void keyBinding_beats_appDefault() {
        // Key 绑定 RB、应用默认 RA，请求 r-b → RB（Key 层优先）
        RouteView ra = route(1, "r-a");
        RouteView rb = route(2, "r-b");
        ConfigSnapshot snap = snapshot(Map.of("r-a", ra, "r-b", rb), List.of(ra, rb));
        var res = RouteBindingResolver.resolve(snap, "r-b", 2L, 1L);
        assertEquals(2L, res.route().route().getId());
        assertEquals(RouteBindingResolver.Source.KEY, res.source());
    }

    @Test
    void unboundKey_inherits_appDefault() {
        RouteView ra = route(1, "r-a");
        RouteView rb = route(2, "r-b");
        ConfigSnapshot snap = snapshot(Map.of("r-a", ra, "r-b", rb), List.of(ra, rb));
        var res = RouteBindingResolver.resolve(snap, "r-a", null, 1L);
        assertEquals(1L, res.route().route().getId());
        assertEquals(RouteBindingResolver.Source.APP, res.source());
    }

    @Test
    void bindingAliasMismatch_fallsBackToGlobal() {
        // Key 绑定 RA(r-a)，请求 r-b（全局存在）→ 全局 RB，不兜底
        RouteView ra = route(1, "r-a");
        RouteView rb = route(2, "r-b");
        ConfigSnapshot snap = snapshot(Map.of("r-a", ra, "r-b", rb), List.of(ra, rb));
        var res = RouteBindingResolver.resolve(snap, "r-b", 1L, null);
        assertEquals(2L, res.route().route().getId());
        assertEquals(RouteBindingResolver.Source.GLOBAL, res.source());
        assertTrue(!res.fallbackUsed());
    }

    @Test
    void globalMiss_fallsBackToBoundRoute_withFallbackFlag() {
        // Key 绑定 RA(r-a)，请求 r-x（全局不存在）→ 兜底 RA，fallbackUsed=true
        RouteView ra = route(1, "r-a");
        ConfigSnapshot snap = snapshot(Map.of("r-a", ra), List.of(ra));
        var res = RouteBindingResolver.resolve(snap, "r-x", 1L, null);
        assertEquals(1L, res.route().route().getId());
        assertEquals(RouteBindingResolver.Source.KEY, res.source());
        assertTrue(res.fallbackUsed());
    }

    @Test
    void noBindingAndGlobalMiss_isNone() {
        RouteView ra = route(1, "r-a");
        ConfigSnapshot snap = snapshot(Map.of("r-a", ra), List.of(ra));
        var res = RouteBindingResolver.resolve(snap, "r-x", null, null);
        assertNull(res.route());
        assertEquals(RouteBindingResolver.Source.NONE, res.source());
    }

    @Test
    void disabledBoundRoute_dropsToNextLayer() {
        // 绑定路由停用（不在 routesById）→ 应用默认层接管；默认也停用 → 全局
        RouteView ra = route(1, "r-a");
        ConfigSnapshot snap = snapshot(Map.of("r-a", ra), List.of(ra));
        var res = RouteBindingResolver.resolve(snap, "r-a", 99L, 1L);
        assertEquals(1L, res.route().route().getId());
        assertEquals(RouteBindingResolver.Source.APP, res.source());
    }

    @Test
    void appDefault_fallback_whenGlobalMiss() {
        // 无 Key 绑定，应用默认 RA，请求 unknown → RA 兜底（APP 源）
        RouteView ra = route(1, "r-a");
        ConfigSnapshot snap = snapshot(Map.of("r-a", ra), List.of(ra));
        var res = RouteBindingResolver.resolve(snap, "unknown-model", null, 1L);
        assertEquals(1L, res.route().route().getId());
        assertEquals(RouteBindingResolver.Source.APP, res.source());
        assertTrue(res.fallbackUsed());
    }

    @Test
    void disabledOrDeletedBinding_degradesToNextLayer() {
        // 绑定 id=99 不在 routesById（停用/删除）→ 降级：请求 r-a 走全局 RG；请求 unknown → NONE
        RouteView rg = route(9, "r-a");
        ConfigSnapshot snap = snapshot(Map.of("r-a", rg), List.of(rg));
        var res1 = RouteBindingResolver.resolve(snap, "r-a", 99L, null);
        assertEquals(9L, res1.route().route().getId());
        assertEquals(RouteBindingResolver.Source.GLOBAL, res1.source());
        var res2 = RouteBindingResolver.resolve(snap, "unknown-model", 99L, null);
        assertNull(res2.route());
        assertEquals(RouteBindingResolver.Source.NONE, res2.source());
    }

    @Test
    void emptySnapshot_returnsNone() {
        var res = RouteBindingResolver.resolve(snapshot(Map.of(), List.of()), "any", 1L, 2L);
        assertNull(res.route());
        assertEquals(RouteBindingResolver.Source.NONE, res.source());
    }
}
