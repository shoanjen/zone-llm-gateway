# Design

## Context

现状：`ConfigCache.Snapshot.routesByAlias` 是全局 `alias → RouteInfo` 映射；`FailoverEngine.plan(alias)` 按别名取链；`CallContext` 已携带 `app`（GwApp）与 `apiKeyId`，但未参与路由解析。`/v1/models` 列表已过认证（可拿到调用者），当前列出全部启用别名。

硬约束（来自项目基线）：fastjson2 禁 jackson；MySQL 8.4.5（zone_llm_gateway 库）；热生效 = admin 写操作 `ConfigCache.invalidate()` + 5s TTL 兜底；管理面/数据面同端口 8215；不新增端口与中间件。

## Goals / Non-Goals

**Goals:**
- 三层解析优先级：Key 绑定 → 应用默认 → 全局 alias 匹配（覆写+兜底语义），每请求 O(1)，纯函数可单测
- 零破坏迁移：两列可空，存量行为逐字节不变
- 绑定生命周期完备：设置校验、删除清引用、停用/删除自动降级
- 控制台最小可用交互：应用卡 ⋯ 菜单设置默认路由、密钥表「路由」列、Routes 反向引用计数

**Non-Goals:**
- `/v1/models` 按调用者视图过滤（列为后续能力 `route-view-filtering`）
- 路由所有权模型改造（路由仍为全局资源，不做 per-app 私有路由）
- 管理操作审计字段扩展（AuditAspect 现有 action 记录已覆盖）
- 应用维度路由白名单（多 alias 可见集控制）

## Decisions

### D1：绑定落列而非独立绑定表

`gw_app.default_route_id BIGINT NULL`、`gw_api_key.route_id BIGINT NULL`。

- 备选 A：独立 `gw_route_binding(scope, scope_id, route_id)` 表——可表达「多绑定」但当前需求每 scope 至多一条，独立表引入 join 与唯一索引复杂度，收益为零。
- 备选 B：`gw_route.app_id` 让路由私有化——改变路由所有权模型，影响现有全局语义与页面模型，超出本变更范围。
- 结论：单列可空外键语义（不建物理 FK，与库内现状一致，靠服务层校验 + 删除清理保证一致）。

### D2：解析器为纯函数 + Snapshot 双索引

- `Snapshot` 增加 `routesById: Map<Long, RouteInfo>`（由 `allRoutes` 构建时同步生成）。
- 新增 `RouteBindingResolver`（gateway-core，纯函数）：

```
resolve(snapshot, alias, apiKeyRouteId, appDefaultRouteId) -> Resolution
Resolution = { route: RouteInfo | null, source: KEY | APP | GLOBAL | NONE, fallbackUsed: boolean }
```

规则（对应 spec 场景）：
1. `candidate = apiKeyRouteId != null ? routesById.get(apiKeyRouteId)
              : appDefaultRouteId != null ? routesById.get(appDefaultRouteId) : null`
   （候选路由停用/删除 → routesById 无此条目 → candidate = null，天然降级）
2. `candidate != null && candidate.route.alias.equals(alias)` → 用 candidate（source=KEY/APP）
3. 否则 `global = routesByAlias.get(alias)` → 命中用 GLOBAL
4. 否则 candidate != null → 用 candidate 兜底（fallbackUsed=true，日志记请求 model 原值）
5. 否则 NONE → 调用方抛 model_not_found

- `FailoverEngine.plan(alias)` → `plan(alias, resolution)`；`GatewayPipeline` 在认证后调用 resolver 一次（CallContext 增加 `routeSource`/`effectiveRouteId` 供日志与观测）。
- Key 停用/应用停用不在此层处理（AccessChain 已在更早阶段拒绝）。

### D3：「覆写+兜底」语义（而非接管视图）

探索阶段两个候选：①接管视图（绑定后无视 model 名）②覆写+兜底（绑定链命中 alias 用之，未命中回落全局，全局无命中用绑定链兜底）。选②：

- 不破坏现网调用（应用还能访问全局其他 alias），「兜底默认」字面语义吻合
- ①是②的超集能力（停用全局路由即可逼近①），后续需要时以 `route-view-filtering` 能力叠加

### D4：观测与兼容

- `gw_request_log` 增加 `effective_route_id BIGINT NULL` 与 `route_source VARCHAR(10) NULL`（KEY/APP/GLOBAL），UsageEvent/CallContext 透传；存量行为列值为 NULL。
- 热生效：绑定写操作复用 `ConfigCache.invalidate()`；解析读 Snapshot 快照，无新增缓存层。
- `RouteController.delete` 在事务中先 `UPDATE gw_app SET default_route_id=NULL WHERE default_route_id=?` 与 `UPDATE gw_api_key SET route_id=NULL WHERE route_id=?`，再删路由，后 invalidate。

### D5：管理面 API 形态

- `PUT /api/admin/apps/{id}` 已存在，patch 支持 `defaultRouteId`（Long/null）；服务层校验：非 null 时路由必须存在且启用，否则 `route_not_found`。
- `PUT /api/admin/keys/{keyId}/route`（新增，body `{routeId: Long|null}`）设置/清除 Key 覆盖；校验 Key 存在、路由存在且启用。
- `GET /api/admin/apps`（分页已支持）records 回显 `defaultRouteAlias`；`GET /apps/{id}/keys` 每行回显 `routeAlias`（null=跟随应用）。
- `GET /api/admin/routes` 每行回显 `refCount`（引用它的应用数 + 密钥数之和）。

## Risks / Trade-offs

- **绑定链与全局链同 alias 冲突**：绑定优先（spec 场景 3.1），管理页通过反向引用计数提示运维；不做同 alias 冲突告警（可后续加）。
- **三层解析增加一次 map 查找**：Snapshot 内存 Map，纳秒级；5s TTL 热更新语义不变。
- **删除路由的清引用与并发**：单实例部署（现状）下事务内清理足够；多实例时依赖 invalidate 广播缺失为已知限制（与现有热更新机制同风险，不在本变更解决）。
- **语义①的缺失**：无法表达「应用只能用一个模型」的硬隔离；spec 明确绑定链不阻断其他 alias 的全局匹配，硬隔离列为 `route-view-filtering` 后续能力。
