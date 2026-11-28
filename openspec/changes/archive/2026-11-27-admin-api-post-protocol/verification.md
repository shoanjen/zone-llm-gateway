# Verification · admin-api-post-protocol

> 验收时间：2026-11-24～27 · 基线：迁移前 170 测试全绿（zone-log-adoption 交付态）

## 一、动作式 POST 协议（spec「动作式 POST 协议」）

**迁移映射（管理面）**：

| 旧 | 新 | Req |
|---|---|---|
| GET /apps?page&size&keyword | POST /apps/page | AppPageReq |
| POST /apps · PUT /apps/{id} · DELETE /apps/{id} | POST /apps/create·update·delete | AppUpsertReq / IdReq |
| PUT /apps/{id}/default-route | POST /apps/default-route | AppDefaultRouteReq |
| GET /apps/{id}/keys + POST /apps/{id}/keys | POST /apps/keys/page·issue | KeyPageReq / KeyIssueReq |
| PUT /keys/{keyId}/status·route·owner · DELETE /keys/{keyId} | POST /keys/status·route·owner·delete | KeyStatusReq / KeyRouteReq / KeyOwnerReq / IdReq |
| GET /routes / POST /routes / PUT /routes/{id} / DELETE | POST /routes/page·create·update·targets·delete | RoutePageReq / RouteUpsertReq / RouteTargetsReq |
| GET /channels / POST·PUT /channels/{id}·clone·probe / models CRUD | POST /channels/page·create·update·delete·clone·probe + /channels/models/create + /models/update·delete | ChannelPageReq / ChannelUpsertReq / ModelUpsertReq / ProbeReq / IdReq |
| GET /providers / POST·PUT·DELETE | POST /providers/page·create·update·delete | ProviderPageReq / ProviderReq(+id) |
| GET /logs?… | POST /logs/page | LogPageReq |
| GET /stats/*（5 端点）/quota/usage | POST 同路径 | TrendReq / RangeReq |
| GET /notifications?limit /audit?size / POST /notifications/{id}/read | POST /notifications/page·read·read-all + /audit/page | NotifListReq / IdReq / AuditPageReq |
| @RequestBody JSONObject（playground） | POST /playground/chat（body=PlaygroundChatReq.toBody()，OpenAI 键名透传） | PlaygroundChatReq |

**GET 白名单（5，grep 审计通过）**：`/logs/{traceId}`、`/channels/{id}/models`、`/apps/{id}/code-samples`、`/auth/me`、`/stats/cost/export.csv`（CSV 为浏览器下载语义；from/to 参数保留）。PUT/DELETE 动词清零 ✅。

## 二、请求契约对象（spec「请求契约对象」）

- 24 个 Req 落 service `request` 包，全部 `extends BaseRequest`（reqId/platform/timestamp 契约字段自动具备）；ChannelUpsertReq/KeyIssueReq/TargetsReq 等本地 DTO 收编
- **实体直收/Map/JSONObject 清零**：Route/App/Model 实体、4 处 Map、1 处 JSONObject 全部替换为 Req；Req→领域转换归服务层（RouteTargetsReq.toTargets()/ModelUpsertReq.toModel()/ChannelUpsertReq.toChannel()）
- **@Valid 实证**：`POST /apps/page {page:-1}` → `BIZ-4001 "page 必须 ≥ 1"`（ jakarta @Min 注解 + 全局异常处理器联动）✅

## 三、分页契约（spec「分页请求契约」）

PageReq 基类（page=1/size=20 缺省 + @Min）；钳制语义保持仓储实现（日志 ≤200/其余 ≤500）；响应 `{total, records}` 结构不变——_routes/page 返回 total/records/refCount 与迁移前一致 ✅。

## 四、契约兼容边界（spec「契约兼容边界」）

- ZoneResult 外壳与 BIZ/SYS 码体系不变（别名重复仍 BIZ-4005、路由不存在仍 BIZ-7001/ROUTE_NOT_FOUND）✅
- 数据面零改动：DataPlaneIntegrationTest 9 场景零改动通过；OpenAI 兼容冒烟一致 ✅
- 认证机制不变：JWT 拦截器原样（suite-auth-migration 另行变更）✅

## 五、前端同步（spec「前端调用同步」）

- 53 处 api() 调用全量切换（24 GET → POST 动作式、12 PUT → update、4 DELETE → delete）；`client.ts` 签名/拦截器/错误码判断零改动
- grep 审计：`'GET'/'PUT'/'DELETE'` 仅白名单端点命中（models 列表/日志详情/code-samples/export.csv）
- `pnpm build` TS 编译通过；**浏览器 10 页走查全过**（dashboard/apps/routes/channels/providers/logs/stats/alerts 关键内容断言 + 写入闭环 create→update→targets→page→delete 真机全通，签名后 create 返回 id=12/13 自增回写）
- 审计链修复：AdminAuditAspect 外壳识别从旧 Result 扩展 ZoneResult（resourceId 此前全 NULL），修复后 create_route resourceId=13 落库 ✅；delete_route resourceId 为 NULL 属既有行为（Void 返回无 data，非回归）

## 六、实施偏差与排障记录

1. **start.sh 增量构建坑（根治）**：`mvn package`（非 clean）在 bootstrap 自身 classes 未变时跳过 fat jar 重建，嵌套 web 变更被无视——真机 502/404 排查两轮后定位；start.sh 改 `clean package` 并注释原因。
2. **仓储 save 自增 id 回写补齐**：六仓储 insert DO 后回写实体 id（旧代码直插 DO 天然携带；Req 化后 create 响应/审计 resourceId 依赖此回写）。
3. **RouteController 映射前缀遗漏**（/page→/routes/page）：浏览器走查"编辑链缺失"暴露——根因 NoResourceFoundException 落 SYS-9999；同步发现 Shell.tsx 未读徽标轮询旧路径 GET /notifications（30s 间隔持续报错），一并切新协议。
4. **PlaygroundController executor 字段**误加 @Autowired（无对应 Bean）→ 上下文加载失败暴露于集成测试；恢复内联初始化。

## 七、回归

`mvn clean test` **170 用例全绿**（含 ArchUnit 六条 + 数据面集成 9 场景零改动）；`pnpm build` 通过。
