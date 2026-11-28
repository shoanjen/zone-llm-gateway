# Spec Delta · admin-api-contract

## Purpose

定义管理面 `/api/admin/**` 对调用方（React 控制台）承诺的对外契约：统一返回体外壳、错误码体系与类别映射、`Zone-Trace-Id` 关联、接口文档可见性，以及与数据面 `/v1/**` 契约的隔离边界。本次重构后，该契约是管理面唯一的错误语义权威来源；既有能力规格（route-app-binding、key-owner-identity）中按类别描述的错误断言均通过本契约的类别映射获得具体码值。

## ADDED Requirements

### Requirement: 管理面统一返回体

`/api/admin/**` 的所有 JSON 响应 SHALL 使用统一返回体外壳 `{success, code, message, data}`：成功时 `success=true` 且 `data` 承载业务数据；失败时 `success=false`、`code` 为规范错误码、`message` 为可直接展示的错误描述。外壳字段名与语义 SHALL 与既有前端解包逻辑（`web/src/api/client.ts` 的 `Result<T>`）保持兼容。

#### Scenario: 成功响应外壳

- **WHEN** 管理面接口处理成功（如查询应用列表）
- **THEN** 响应体外壳为 `success=true`（code 为二方包成功码 `SUCCESS`，替代旧 `ok`；前端仅以 `success` 判定成功，解包兼容），`data` 为业务数据

#### Scenario: 失败响应外壳

- **WHEN** 管理面接口处理失败（业务规则拒绝、参数非法或系统异常）
- **THEN** 响应体外壳为 `success=false`，`code` 为下述错误码体系中的码值，`message` 为可读错误描述

### Requirement: 错误码体系

管理面错误码 SHALL 采用 `BIZ-`（业务）/`SYS-`（系统）两段式码体系：参数校验失败 SHALL 返回 `BIZ-4001` 且 message 含字段级提示；未认证/会话失效 SHALL 返回 `BIZ-4002`；已认证但权限不足 SHALL 返回 `BIZ-4003`；资源不存在 SHALL 可返回 `BIZ-4004`；未捕获系统异常 SHALL 兜底 `SYS-9999` 且 message 为通用提示（堆栈仅落服务端日志）。网关特有业务类别 SHALL 使用 `BIZ-7xxx` 段码值，且 `BIZ-4001–4099` 内置段与 `SYS-` 段 SHALL NOT 被自定义码侵占。

#### Scenario: 参数校验失败

- **WHEN** 管理面请求体校验失败（如签发密钥缺少必填字段）
- **THEN** 返回 `code=BIZ-4001`，message 包含具体字段与原因提示

#### Scenario: 未认证

- **WHEN** 携带无效或过期 JWT 访问管理面接口
- **THEN** 返回 `code=BIZ-4002`；前端据此清除本地会话并跳转登录页

#### Scenario: 系统异常兜底

- **WHEN** 管理面接口抛出未捕获异常
- **THEN** 返回 `code=SYS-9999` 与通用提示，不泄漏堆栈与内部细节；服务端日志可通过 traceId 检索定位

#### Scenario: 自定义业务码落段

- **WHEN** 管理面业务规则被拒绝（如路由不存在、应用已禁用、密钥归属冲突）
- **THEN** 返回对应 `BIZ-7xxx` 段错误码；码值→类别→语义的映射登记于项目错误码登记文档

### Requirement: 错误类别语义保持

既有规格与实现中按类别描述的管理面错误行为 SHALL 全部保留：每个既有错误类别（`unauthorized`/`forbidden`/`conflict`/`not_found`/`app_disabled`/`route_not_found` 类等）在新码体系下 SHALL 有唯一对应码值，类别间 SHALL NOT 合并、语义 SHALL NOT 弱化。

#### Scenario: 路由绑定错误类别不变

- **WHEN** 管理员为应用设置指向不存在路由的默认路由（route-app-binding 规格场景）
- **THEN** 返回 route_not_found 类别对应的 `BIZ-7xxx` 码，应用默认路由保持不变，断言语义与既有规格一致

#### Scenario: 密钥归属冲突类别不变

- **WHEN** 对已设置归属人的密钥重复补录归属人（key-owner-identity 规格场景）
- **THEN** 返回 conflict 类别对应的 `BIZ-7xxx` 码，拒绝语义不变

### Requirement: Zone-Trace-Id 关联

管理面每个响应 SHALL 携带 `Zone-Trace-Id` 响应头：请求已携带该头时 SHALL 原样透传，未携带时 SHALL 生成新值回写；错误日志 SHALL 可用该值与请求关联。

#### Scenario: 入站透传

- **WHEN** 调用方请求头携带 `Zone-Trace-Id: t-123`
- **THEN** 响应头回写同一 `t-123`，服务端日志记录与之关联

#### Scenario: 自动生成

- **WHEN** 请求未携带 `Zone-Trace-Id`
- **THEN** 响应头返回新生成的 traceId

### Requirement: 管理面接口文档

dev 环境 SHALL 提供管理面接口文档端点（Knife4j `/doc.html`），且 SHALL 受 basic 认证保护；prod 环境 SHALL 禁用文档端点。数据面 `/v1/**` 端点行为不受文档功能影响。

#### Scenario: dev 可访问

- **WHEN** dev 环境访问 `/doc.html` 并通过 basic 认证
- **THEN** 返回管理面接口文档页面，管理面端点分组可见

#### Scenario: prod 禁用

- **WHEN** prod 环境访问 `/doc.html`
- **THEN** 端点不可达（404 或明确拒绝），不暴露任何接口元数据

### Requirement: 契约面隔离

数据面 `/v1/**` SHALL NOT 使用管理面返回体外壳与错误码体系：错误响应 SHALL 保持 OpenAI 兼容格式（`error.message`/`error.type`/`error.code`），SSE 流式响应的帧序列与协议行为 SHALL 与重构前一致；重构引入的链路追踪 SHALL 仅以增量响应头（如 `Zone-Trace-Id`）形式出现，SHALL NOT 改动既有数据面响应头与帧格式语义。

#### Scenario: 数据面错误格式不变

- **WHEN** 数据面请求携带无效 API Key
- **THEN** 错误响应为 OpenAI 兼容格式（非 ZoneResult 外壳），HTTP 状态码与既有行为一致

#### Scenario: 流式透传不变

- **WHEN** 数据面 SSE 流式请求正常转发或中途失败
- **THEN** 帧序列、心跳与结束行为与既有基线一致（压测零丢帧基线保持）；响应头仅允许新增追踪标识头
