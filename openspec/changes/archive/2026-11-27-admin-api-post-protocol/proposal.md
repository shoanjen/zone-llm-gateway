# Proposal · admin-api-post-protocol

## Why

管理面协议现状为 RESTful 混合动词：23 个 GET 端点携带 41 个 `@RequestParam`，5 处 Controller 直接收领域实体（Route/App/Model）、4 处 `Map<String,Object>`、1 处 `JSONObject` 入参。请求契约层因此缺位：入参无法继承二方包 `BaseRequest`（reqId/platform/timestamp 等终端契约字段），`@Valid` 校验注解无处安放（部分校验散落在应用服务手工抛 IllegalStateException），未来叠加 suite 签名链（@ZoneSignCheck 校验请求体签名）也没有稳定的请求体可签。重构（refactor-ddd-boot-alignment）以行为保持为第一目标刻意保留原入参形态，本变更补齐该契约层并把管理面统一为 POST 动作式协议（explore 会话 2026-11-23 确认方向）。

## What Changes

- **BREAKING**：管理面 23 个 GET 查询端点转 POST 动作式（`/apps/page` 等），查询参数封装进 Req 请求体
- **BREAKING**：写入端点统一动作词 POST（`PUT /apps/{id}` → `POST /apps/update`、`DELETE /apps/{id}` → `POST /apps/delete`）
- 全部请求体 Req extends BaseRequest，`@Valid` 校验注解落 Req（BIZ-4001 字段级提示全面生效）
- 消灭实体直收与无契约入参：Route/App/Model 实体、`Map<String,Object>`、`JSONObject` 全部替换为 Req
- 分页契约收敛：`PageReq extends BaseRequest`（page/size），钳制语义保持（size ≤200/500 既有上限不变）
- GET 白名单保留：路径参数详情（`/logs/{traceId}`、`/channels/{id}/models` 等）、`/auth/me`、CSV 导出（浏览器下载语义）
- 数据面 `/v1/**` OpenAI 兼容协议不受影响；ZoneResult 外壳与 BIZ 码体系不变（admin-api-contract 既有承诺）
- 前端 `client.ts` 签名不变（`api(method, path, data)`），10 页全部调用点同步改造

### 不变项（硬约束）

- 端口与路径前缀（8215 + `/api/admin`）、鉴权体系（JWT 拦截器——suite-auth-migration 变更另行处理）、错误码登记、返回体外壳、Knife4j/Actuator
- 数据面 `/v1/**` 契约面隔离（OpenAI 兼容错误体、SSE 透传）零变化

## Capabilities

### New Capabilities

- `admin-api-protocol`: 管理面协议契约——动作式 POST 约定、请求契约对象（继承 BaseRequest）、分页契约、GET 白名单、前端同步。端点「做什么」仍由 admin-api 各 Requirement 承载，本能力只约束「请求怎么发」。

### Modified Capabilities

（无——admin-api 既有 Requirement 均描述行为语义、不锚定 HTTP 动词（已核查全文）；admin-api-contract 外壳契约由「契约兼容边界」Requirement 显式保护。）

## Impact

- **后端**：web 层 12 个控制器入参改造；service 层 Req 补齐（`request` 包扩展）+ 应用服务签名微调；Route/App/Model 实体直收消灭（Req→领域的转换归应用服务）
- **前端**：`client.ts` 注释与错误码不变，10 页全部调用点 method/body 切换 + TypeScript Req 类型
- **测试**：既有 service 层单测入参形态同步（Route/Provider/App 等用例）；集成测试数据面不受影响
- **规格**：新能力 admin-api-protocol 落地后成为管理面协议的唯一契约来源
