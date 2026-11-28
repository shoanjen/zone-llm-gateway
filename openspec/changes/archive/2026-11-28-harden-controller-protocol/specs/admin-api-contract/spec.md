# Spec Delta

## ADDED Requirements

### Requirement: 写端点出参非空

管理面全部端点 SHALL 返回携带业务语义的出参：状态变更端点 MUST 返回资源后置状态 Res（调用方可直接刷新界面）；资源删除或无资源存续的端点 MUST 返回语义确认 Res（含资源标识/影响计数/时间戳之一）；文件下载端点 MUST 返回带响应头的字节载荷。`ZoneResult<Void>` 与 void 方法 MUST NOT 出现在管理面接口协议中。

#### Scenario: 状态变更返回后置状态

- **WHEN** 管理员调用密钥启停（/keys/status）、归属设置（/keys/owner）或路由绑定（/keys/route）
- **THEN** 响应 data 为该密钥的后置状态 Res（含变更后的 status/owner/routeId），前端可直接替换列表行

#### Scenario: 删除返回语义确认

- **WHEN** 管理员调用任一删除端点（apps/delete、keys/delete、channels/delete、models/delete、providers/delete、routes/delete）
- **THEN** 响应 data 携带被删资源标识与资源类型（DeletedRes），不再为 null

#### Scenario: 无资源端点返回影响计数或时间戳

- **WHEN** 管理员调用 notifications/read-all 或 auth/logout
- **THEN** 响应 data 携带影响计数（MarkedRes.markedCount）或吊销时间戳（LogoutRes.revokedAt），不再为 null

#### Scenario: 文件下载返回字节载荷

- **WHEN** 管理员请求 stats/cost/export.csv
- **THEN** 端点返回带 Content-Disposition 头的字节载荷（非 void 方法），CSV 内容与既有格式逐字节一致

#### Scenario: 协议豁免边界

- **WHEN** 请求落在已声明协议豁免的端点（数据面 OpenAI 流式/非流式、Playground SSE 双协议）
- **THEN** 该类端点不受本 requirement 约束（豁免须在 capability spec 或 controller 注释中显式声明）

### Requirement: 解析边界参数语义

管理面接口对请求入参中数字、日期等格式化字段的解析 SHALL 在应用层定码翻译：格式非法 MUST 返回 BIZ-4001（含字段级提示），MUST NOT 以未捕获的 NumberFormatException/DateTimeParseException 落入 SYS-9999 兜底。

#### Scenario: 密钥 id 格式非法

- **WHEN** code-samples 请求携带 keyId=abc
- **THEN** 响应 code 为 BIZ-4001，message 含「keyId」字段语义，HTTP 200

#### Scenario: 统计区间格式非法

- **WHEN** stats/by-app 请求携带 from=2026/11/01（非 yyyy-MM-dd）
- **THEN** 响应 code 为 BIZ-4001，message 含区间字段语义

#### Scenario: 合法格式不受影响

- **WHEN** 请求携带 keyId=42、from=2026-11-01
- **THEN** 正常执行，行为与改造前一致
