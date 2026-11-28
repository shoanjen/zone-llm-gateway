# Spec Delta · data-plane

## Purpose

为下游应用提供 OpenAI 兼容的大模型统一接入端点：应用密钥鉴权、对话补全（流式/非流式）、模型清单、SSE 字节级透传与断连取消、统一错误体与可追溯 trace 标识。

## ADDED Requirements

### Requirement: OpenAI 兼容对话端点

数据面 SHALL 提供 `POST /v1/chat/completions`，接受 OpenAI ChatCompletion 请求体（messages、model、temperature、top_p、max_tokens、tools、tool_choice、response_format、stream_options 等字段），并在流式与非流式两种模式下返回 OpenAI 结构的响应。除按路由别名解析上游模型外，请求字段 SHALL 原样透传，不做语义裁剪。

#### Scenario: 非流式调用成功

- **WHEN** 持有效密钥的应用以 `stream=false` 请求别名 `glm-4-flash`，且其容灾链中首个可用上游正常返回
- **THEN** 响应 HTTP 200，响应体为 OpenAI ChatCompletion 结构（id/choices/usage），响应头含 `X-Gw-Trace-Id` 与实际服务渠道标识 `X-Gw-Channel`

#### Scenario: 参数与扩展字段透传

- **WHEN** 请求体携带 tools 与自定义参数，经 mock 渠道转发
- **THEN** mock 渠道收到的上游请求体完整包含这些字段，且 `model` 字段已被替换为该候选的上游模型名

### Requirement: 流式响应透传

数据面 SHALL 以 SSE 逐帧透传上游响应，帧格式与 OpenAI 一致（`data: {chunk}` 行与终止帧 `data: [DONE]`），且 MUST NOT 整包缓冲：上游每一帧到达后立即向客户端转发。旁路解析仅用于计量，MUST NOT 改写透传内容。

#### Scenario: 流式帧格式与保真

- **WHEN** `stream=true` 调用正常上游并携带 `stream_options.include_usage=true`
- **THEN** 客户端收到以 `data: ` 前缀的增量帧序列，内容与上游帧一致，最后包含 usage 帧与 `data: [DONE]` 终止帧

#### Scenario: 客户端断连取消上游

- **WHEN** 流式过程中客户端断开连接
- **THEN** 网关在 1 秒内取消对上游的请求（mock 渠道的活跃流计数归零），本次调用按已产生用量计量并落日志

#### Scenario: 流式计量

- **WHEN** 流式调用正常结束
- **THEN** 日志记录首 token 延迟（TTFT）、总延迟与 token 用量；上游 usage 缺失时以估算值记录并标记 estimated

### Requirement: 模型列表端点

数据面 SHALL 提供 `GET /v1/models` 与 `GET /v1/models/{model}`，返回启用的对外路由别名清单，MUST NOT 暴露渠道、上游凭据或内部候选细节。

#### Scenario: 模型清单可被 SDK 消费

- **WHEN** 持有效密钥调用 `GET /v1/models`
- **THEN** 返回 OpenAI models 结构，data 数组仅含启用状态的对外别名

### Requirement: 数据面鉴权

数据面所有端点 SHALL 校验 `Authorization: Bearer sk-llm-*`：密钥存在且启用、所属应用启用、未过期才放行；否则返回 401。无效与禁用 SHALL 返回同一错误语义（不区分不存在/禁用，防枚举）。密钥禁用 SHALL 在 1 秒内对后续请求生效。

#### Scenario: 有效密钥放行

- **WHEN** 使用刚签发且启用的密钥调用数据面
- **THEN** 请求通过鉴权进入路由，密钥的 last_used_at 被更新

#### Scenario: 无效或禁用密钥拒绝

- **WHEN** 使用不存在的密钥、已禁用的密钥或已过期的密钥调用数据面
- **THEN** 均返回 HTTP 401 与 `invalid_api_key` 错误体，且禁用操作完成后立即生效（无需重启或等待缓存过期）

### Requirement: 统一错误体与可追溯性

数据面 MUST 以 OpenAI 风格错误体返回失败：`{"error":{"message","type","code","trace_id"}}`；HTTP 状态符合：401 invalid_api_key、403 quota_exceeded/app_disabled、429 rate_limit_exceeded/all_channels_rate_limited、400 invalid_request_error、502 all_channels_failed、504 upstream_timeout。

#### Scenario: 错误可归因

- **WHEN** 任意数据面请求失败
- **THEN** 错误体携带 trace_id，且该 trace_id 与响应头 `X-Gw-Trace-Id` 及请求日志中的 trace_id 一致，可据此在管理台检索本次调用的完整重试链路

### Requirement: 数据面性能约束

在 mock 渠道压测条件下，网关自身附加延迟（不含上游生成时间）SHALL 满足：非流式与流式首帧 p99 ≤ 30ms；单实例 SHALL 承载 ≥ 200 并发 SSE 长连接且无丢帧。

#### Scenario: 压测达标

- **WHEN** 以 k6 对 mock 渠道发起 200 并发流式请求
- **THEN** 网关附加延迟 p99 ≤ 30ms、帧零丢失、连接取消行为正确
