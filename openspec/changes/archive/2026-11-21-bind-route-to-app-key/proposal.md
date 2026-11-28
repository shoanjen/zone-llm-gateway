# Proposal

## Why

路由目前是全局命名空间：`Snapshot.routesByAlias` 把 alias 一对一映射到容灾链，所有应用、所有 API Key 共享同一套路由。无法表达「应用 A 的 glm-4-flash 走智谱主渠道、应用 B 的同名模型走备份渠道」这类租户级差异，也无法给某个应用固定一条专属链路。随着接入应用增多（多租户/多环境隔离），按应用与密钥粒度定制路由成为数据面的核心缺口。

## What Changes

- 新增应用级默认路由：`gw_app.default_route_id`（可空）。设置后，该应用的请求在三层解析中优于此全局匹配。
- 新增密钥级路由覆盖：`gw_api_key.route_id`（可空）。API Key 显式绑定的路由优先于应用默认。
- 数据面路由解析改为三层优先级：**Key 绑定 → 应用默认 → 全局 alias 匹配 → model_not_found**（覆写+兜底语义：绑定/默认链命中请求 alias 时直接使用；未命中时回落全局匹配；全局也没有时用绑定链兜底，详见 design.md）。
- 管理面：应用支持设置/清除默认路由（校验路由存在且启用）；密钥支持设置/清除路由覆盖；删除路由时自动清空应用与密钥侧的引用。
- 控制台：应用卡 ⋯ 菜单新增「默认路由」设置弹窗；密钥展开表格新增「路由」列（未绑定显示「跟随应用」）；路由管理页新增反向引用计数（被多少应用/密钥引用）。
- `/v1/models` 按调用者视图过滤暂不实现（列为后续能力），本版所有调用者仍可见全部启用别名。
- 兼容性：两列均可空，存量数据解析行为与现状完全一致（NULL = 走全局 alias 匹配），零破坏迁移。

## Capabilities

### New Capabilities
- `route-app-binding`: 应用与密钥的路由绑定能力——应用默认路由链、API Key 路由覆盖、数据面三层解析优先级、绑定生命周期（校验/清除/降级）。

### Modified Capabilities

（无。现有路由能力（llm-routing）的 requirement 不变：alias 匹配、容灾链、热生效语义保持；本变更为其上叠加的解析前置层，作为新能力 `route-app-binding` 独立描述。）

## Impact

- **DB**：`zone_llm_gateway` 新迁移——`gw_app` 加列 `default_route_id BIGINT NULL`；`gw_api_key` 加列 `route_id BIGINT NULL`。
- **数据面（gateway-core）**：`ConfigCache.Snapshot` 增加 `routesById` 索引；新增绑定解析器（纯函数，便于单测）；`FailoverEngine.plan` 从 `plan(alias)` 改为 `plan(alias, ctx)`，调用方 `GatewayPipeline` 传入 `CallContext`。
- **管理面（gateway-admin）**：`AppController`（默认路由 set/clear + 校验）、`AppController.keys`（Key 路由 set/clear + 校验）、`RouteController.delete`（删除时清空引用）、列表接口回显绑定。
- **控制台（web）**：`Apps.tsx`（⋯ 菜单「默认路由」、密钥表「路由」列、路由下拉数据源）、`Routes.tsx`（反向引用计数列）。
- **观测**：`gw_request_log` 增加 `effective_route_id`（建议项，随本变更一并落地，便于审计实际生效链路）。
