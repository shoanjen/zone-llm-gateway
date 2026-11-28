# Tasks · admin-api-post-protocol

> 验证基线：每小节完成 `mvn test` 全绿再进入下一节；前端切换与对应后端小节同批交付（避免中间态断链）。BREAKING 变更，前后端必须同变更内完成。

## 1. 契约基类

- [x] 1.1 `PageReq extends BaseRequest`（page=1/size=20 缺省 + @Min 校验）与 `IdReq`（@NotNull id）、`StatusReq`（id + status）、`RouteIdReq`（routeId 可空语义）落 service `request` 包；验证 `mvn compile` 绿
- [x] 1.2 各资源 PageReq/UpsertReq 定义（App/Route/Channel/Model/Provider/Log/KeyPageReq + AppUpsertReq/RouteUpsertReq/ModelUpsertReq 等，字段与旧查询参数同名 + @Valid 注解）；验证编译绿且字段清单与旧入参对照记录在案

## 2. 只读端点 POST 化（后端+前端同批）

- [x] 2.1 Log/Stats/Monitor/Notification/CodeGen 查询端点 → `POST /<资源>/page` 等（Controller 收 Req、service 签名同步、仓储查询条件从 Req 提取）；对应页面（Logs/Stats/Dashboard/Alerts/Apps 代码生成弹窗）调用点切换；验证 `mvn test` 绿 + 页面功能冒烟
- [x] 2.2 导出 CSV 保留 GET（白名单）并在 spec 场景核对；Playground chat 保持 POST JSON（入参封装 PlaygroundChatReq extends BaseRequest，替换 JSONObject）；验证编译绿

## 3. 写入端点 POST 化（逐资源，后端+前端同批）

- [x] 3.1 Route：`POST /routes/page|create|update|delete` + `POST /routes/targets`（TargetsReq 继承 BaseRequest）；RouteUpsertReq 替换实体直收（name 兜底 alias 规则在应用服务保持）；Routes.tsx 调用点切换；RouteAdminServiceTest 入参形态同步；验证单测绿 + 页面走查
- [x] 3.2 App/Key：`POST /apps/page|create|update|delete` + `POST /apps/default-route`（RouteIdReq）+ `POST /apps/keys/page|issue` + `POST /keys/update`(status)/`/keys/owner`/`/keys/delete`（IdReq/StatusReq）；AppUpsertReq/KeyIssueReq 替换实体直收与 Map；Apps.tsx 调用点切换；AppAdminServiceTest 同步；验证同上
- [x] 3.3 Channel/Model/Provider：`POST /channels/page|create|update|delete|clone|probe`（探测统一 body {ids?}）+ `POST /channels/models/create`、`POST /models/update|delete`（ModelUpsertReq 替换实体直收）+ `POST /providers/page|create|update|delete`（ProviderReq 已继承，补 @Valid 注解）；Channels.tsx/Providers.tsx 切换；ProviderAdminServiceTest 同步；验证同上
- [x] 3.4 Auth/登出：`POST /auth/login`（LoginReq 补 @NotBlank）保持；本变更不动鉴权机制（suite-auth-migration 另行）
- [x] 3.5 白名单核对：`/auth/me`、`/logs/{traceId}`、`/channels/{id}/models`（子资源列表——无过滤参数保留 GET 或并入 page 化，二选一记录于 spec 一致）、`/stats/cost/export.csv` 保留；验证 grep `@GetMapping|@PutMapping|@DeleteMapping` 在管理面控制器命中仅为白名单

## 4. 前端收口

- [x] 4.1 web/src 全量 grep：`api('GET'`/`api('PUT'`/`api('DELETE'` 仅白名单端点命中；`client.ts` 注释更新（协议说明）；TypeScript Req interface 与后端字段一一对照表
- [x] 4.2 浏览器走查 10 页（列表/筛选/新建/编辑/删除/导出/Playground 对话），网络面板确认无旧动词请求、筛选条件实际生效

## 5. 全量回归验收

- [x] 5.1 `mvn clean test` 全绿（service 层用例入参形态已同步）；数据面集成 9 场景不受影响（DataPlaneIntegrationTest 零改动通过）
- [x] 5.2 spec 逐 Scenario 验收记录 verification.md（动作式协议/校验 BIZ-4001/分页钳制/白名单/契约兼容/前端同步六条 Requirement）
- [x] 5.3 文档回填：AGENTS.md 存根备注协议形态、docs/错误码登记.md 不变确认、memory 更新

## Workflow follow-up（归档阶段）

- 验收后 /openspec-verify-change 复核 → /openspec-archive-change（admin-api-protocol 落 openspec/specs/）
- suite-auth-migration 可在此变更之后实施（Req 请求体就位后签名链有稳定可签对象）
