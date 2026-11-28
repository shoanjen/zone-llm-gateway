# Spec Delta

## ADDED Requirements

### Requirement: 路径前缀生态锚定

数据面路径前缀 SHALL 保持 `/v1`：该版本段由 OpenAI 生态约定锚定（调用方 `base_url` 以 `/v1` 结尾、SDK 拼接 `/chat/completions`）。本前缀不受「api/v1/xxx」通用版本化格式约束，作为已声明的生态锚定豁免；管理面路径的版本化（/api/admin/v1）不适用于数据面。

#### Scenario: OpenAI SDK 开箱即用

- **WHEN** 调用方以 base_url=`http://<host>:8215/v1` 配置任意标准 OpenAI SDK 并发起 chat/completions 请求
- **THEN** 请求命中数据面端点，无需路径适配

#### Scenario: 管理面版本化不扩散

- **WHEN** 管理面路径前缀为 /api/admin/v1
- **THEN** 数据面前缀仍为 /v1（两面前缀各自独立锚定）

### Requirement: chat 编排归应用层

数据面 chat/completions 端点 SHALL 将认证后编排（请求摘要加工、流式订阅接线、断连轮询与上游取消、错误事件组装、并发额度释放）交由应用层执行；接入层 MUST 只保留传输适配（头提取、响应头设置、写出原语）。本 requirement 为编排位置约束，wire protocol MUST 逐字节不变（data: 行格式、[DONE]、错误体形状、X-Gw-* 响应头）。

#### Scenario: 非流式调用行为不变

- **WHEN** 以合法 Bearer 密钥发起非流式请求
- **THEN** 响应体/响应头（X-Gw-Channel、X-Gw-Retried、X-Gw-Trace-Id）与改造前逐字节一致，并发额度在成功与失败路径均被释放

#### Scenario: 流式调用行为不变

- **WHEN** 以合法 Bearer 密钥发起流式请求，上游正常完成/上游报错/客户端中途断连三种情形
- **THEN** 帧序列、错误事件（含 trace_id）、[DONE] 终止、断连取消时序与改造前一致；三种情形下并发额度均被释放

#### Scenario: 请求摘要仍落库

- **WHEN** 发起任一 chat 请求且摘要开关开启
- **THEN** gw_request_log.summary 携带脱敏截断后的摘要（加工在应用层完成，日志语义不变）
