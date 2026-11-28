# Design · admin-api-post-protocol

## Context

管理面协议现状（重构 refactor-ddd-boot-alignment 交付后）：23 个 GET 端点 + 41 个 @RequestParam、5 处实体直收（Route/App/Model，为旧代码原样搬迁）、4 处 Map、1 处 JSONObject（playground）；Req 层仅 2 处继承 BaseRequest（LoginReq/ProviderReq）。二方包 BaseRequest 提供 reqId/platform/ip/deviceId/os/version/timestamp 契约字段（不含分页字段——分页需自定义 PageReq）。动机与范围见 proposal.md。

## Goals / Non-Goals

**Goals:**

- 管理面查询/写入全量 POST 动作式 + Req 契约对象，@Valid 校验进 Req
- 消灭实体直收/Map/JSONObject 入参；Req→领域转换归应用服务/装配器
- 前端 10 页调用点同步，功能零回归

**Non-Goals:**

- 不改鉴权机制（JWT 拦截器原样——suite-auth-migration 变更处理）
- 不改返回体外壳/错误码/端点行为语义（admin-api Requirement 不动）
- 不动数据面 `/v1/**`（OpenAI 兼容协议固定）
- 不做接口版本共存/灰度双跑（dev 环境一次性切换，前后端同变更内交付）

## Decisions

### D1 动作词路由风格（action-style POST）

备选：① 全 POST 动作词（`/apps/page`、`/apps/update`）；② 保留 RESTful 动词、仅查询改 POST + body。选 ①：用户决策明确（GET 参数过多无法继承 BaseRequest、尽量 POST）；动作词风格语义扁平、与 BaseRequest 签名链（对请求体整体签名）天然配合、避免 PUT/DELETE 在部分代理下的兼容性问题。资源级动作（启用/禁用/绑定默认路由）统一 `POST /<资源>/<动作>` + IdReq/StatusReq。

### D2 Req 落位与转换链

Req 统一放 service 层 `request` 包（既有 LoginReq/ProviderReq 已在此，模块归属合规——request 属接口契约）。转换链：Controller 收 `@Valid @RequestBody XxxReq` → 应用服务方法签名改为收 Req（简单场景）或经 Assembler 转领域对象（字段映射复杂场景）。实体直收消灭映射：RouteController create/update 的 Route → `RouteUpsertReq`；AppController 的 App → `AppUpsertReq`（含治理参数 qpm/concurrency/配额）；ChannelController 的 Model → `ModelUpsertReq`、ChannelUpsertReq 改继承 BaseRequest。KeyIssueReq/TargetsReq 既有类补继承与校验注解。

### D3 分页基类与钳制

`PageReq extends BaseRequest { @Min(1) page=1; @Min(1) size=20 }` + 各资源子类（AppPageReq/LogPageReq/RoutePageReq…）加过滤字段。钳制逻辑留在仓储实现（`Math.min(size, 200/500)`），与现状一致——不在 Req 层 @Max 硬拒，避免改变既有「超限自动钳制」行为。

### D4 GET 白名单

路径参数详情（`/logs/{traceId}`、`/models/{alias}`、`/channels/{id}/models`、`/apps/{id}/code-samples`、`/channels/{id}/probe` 单渠道探测?——probe 是动作，改 `POST /channels/probe` 统一，单渠道并入 ids 参数）、`/auth/me`（无请求体）、`/stats/cost/export.csv`（浏览器下载 Content-Disposition 依赖 GET 导航）。数据面端点不在管理面协议范围。

### D5 前端改造策略

client.ts 零改动（签名/拦截器/错误码判断全保留）；页面逐页切换 `api('POST', '/apps/page', { page, size, keyword })`；每页顶部定义 TS Req interface 与后端字段一一对应（字段名刻意与旧查询参数同名，避免静默 undefined）。走查以浏览器网络面板无旧动词请求为验收。

### D6 实施顺序（小步全绿）

契约基类（PageReq/IdReq/StatusReq 等）→ 只读端点（Log/Stats/Monitor/Notification/CodeGen）→ 写入端点（Route/App/Channel/Provider/Auth-logout）→ 前端同步 → 清理与自查。每步 `mvn test` 全绿。

## Risks / Trade-offs

- [前端调用点遗漏（10 页 ~40 处 api 调用）] → 页面逐页改 + 浏览器走查 10 页（网络面板核验）+ grep `'GET'`/`'PUT'`/`'DELETE'` 在 web/src 调用点零命中
- [Req 字段与旧查询参数名不一致导致静默 undefined] → 字段名刻意同名；走查核对筛选条件实际生效
- [实体直收字段比 Req 多（如 id/createdAt 回显字段混入入参）] → Req 只含可写集；回显继续走 Res/实体（既有行为）
- [集成测试覆盖管理面请求形态] → 管理面相关用例（若有）同步改造；数据面 9 场景不动
- [Knife4j 文档分组跟随新注解自动更新] → 验收时核对 /doc.html 端点形态

## Migration Plan

1. 基类与低风险只读端点先行（前后端同 PR 内完成该批页面切换）
2. 写入端点逐资源迁移（Route → App → Channel → Provider），每资源后端+前端同步切换
3. 清理：退役旧路由、grep 自查、全量回归 + 10 页走查
4. 回滚：单批内还原该批 Controller/页面（无 schema/外部副作用，回滚零成本）

## Open Questions

（无——路由风格、白名单边界、钳制语义均已定；签名链叠加属 suite-auth-migration 后续。）
