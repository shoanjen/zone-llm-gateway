# Tasks

## 1. 数据库迁移

- [x] 1.1 新增迁移 SQL（scripts/sql 增量文件）：`ALTER TABLE gw_app ADD COLUMN default_route_id BIGINT NULL`、`ALTER TABLE gw_api_key ADD COLUMN route_id BIGINT NULL`、`ALTER TABLE gw_request_log ADD COLUMN effective_route_id BIGINT NULL, ADD COLUMN route_source VARCHAR(10) NULL`；同步更新建库基线 SQL
- [x] 1.2 在本地库执行迁移并验证列存在与存量行为（NULL）

## 2. DAO 与配置缓存

- [x] 2.1 `GwApp` 增加 `defaultRouteId`、`GwApiKey` 增加 `routeId`、`GwRequestLog` 增加 `effectiveRouteId`/`routeSource` 字段（MyBatis-Plus 映射自动生效）
- [x] 2.2 `ConfigCache.Snapshot` 增加 `routesById: Map<Long, RouteInfo>`（build 时由 allRoutes 同步生成）

## 3. 路由绑定解析器（数据面）

- [x] 3.1 新增 `RouteBindingResolver`（gateway-core，纯函数）：按 design D2 实现 KEY→APP→GLOBAL→NONE 解析，输出 Resolution{route, source, fallbackUsed}；单元测试覆盖 spec 全部 7 个场景（含绑定链停用/删除降级、同 alias 绑定优先、全局无命中兜底、双空回落现状）
- [x] 3.2 `CallContext` 增加 `routeSource`/`effectiveRouteId`；`GatewayPipeline` 认证后调用解析器并把 Resolution 传入 FailoverEngine（`plan(alias)` → `plan(resolution)`），路由未命中错误信息保持 model_not_found
- [x] 3.3 `UsageEvent`/日志落库链路透传 `effectiveRouteId`/`routeSource` 写入 gw_request_log
- [x] 3.4 集成测试：e2e 七步链路新增场景——Key 绑定链 B 时请求 alias 命中 B 走 B；请求全局 alias 走全局；请求未知 alias 兜底走绑定链；清绑定后回到现状行为

## 4. 管理面 API

- [x] 4.1 `AppController`：patch 支持 `defaultRouteId`（null 清除；非 null 校验路由存在且启用，否则 route_not_found）；应用分页 records 回显 `defaultRouteAlias`
- [x] 4.2 `AppController` 新增 `PUT /keys/{keyId}/route`（body `{routeId|null}`，校验同上）；`GET /apps/{id}/keys` 每行回显 `routeAlias`
- [x] 4.3 `RouteController.delete`：事务内清空 `gw_app.default_route_id` 与 `gw_api_key.route_id` 引用后删除 + invalidate；`GET /routes` 每行回显 `refCount`（应用默认引用数 + Key 绑定数）
- [x] 4.4 单测：设置/清除默认路由（含非法 routeId 拒绝）、Key 路由设置/清除、删除路由清引用（引用计数归零）、路由停用后设置被拒

## 5. 控制台

- [x] 5.1 `Apps.tsx`：卡 ⋯ 菜单加「默认路由…」弹窗（路由下拉=启用路由列表 + 「未设置」选项，保存调 patch）；应用卡指标行显示默认路由 alias 徽章（未设置不显示）
- [x] 5.2 `Apps.tsx` 密钥展开表格加「路由」列：绑定显示 alias（可点击改绑弹窗），未绑定显示「跟随应用」灰字；行内「改绑」入口（路由下拉 + 清除）
- [x] 5.3 `Routes.tsx`：卡片头部显示反向引用计数（`被 N 个应用/密钥引用`，refCount=0 显示「未引用」灰字）；删除确认文案列出引用数
- [x] 5.4 `types`/api client 对齐新字段；控制台 build 通过

## 6. 验收与文档

- [x] 6.1 全量测试通过（gateway-core/admin 单测 + 集成测试），后端 `mvn test`、前端 `pnpm build`
- [x] 6.2 浏览器验收：设置应用默认路由 → Key 未绑定走默认链 → Key 绑定链 B 覆盖 → 删除路由引用清理 → 控制台各处回显正确；截图对照
- [x] 6.3 更新 docs（管理面 API 文档：新端点与字段；数据面文档：三层解析语义）
