# usage-governance Specification

## Purpose

对数据面流量实施治理与观测：应用级限流与 token 配额、请求全量计量落库、日聚合与成本估算、管理面操作审计、以及渠道/配额异常的告警通知。

## Requirements

### Requirement: QPM 限流

系统 SHALL 按应用执行每分钟请求数限制（默认 60，应用可覆盖），计数基于分钟级固定窗口；超限请求 MUST 返回 429 `rate_limit_exceeded`，未超限放行。Redis 不可用时 SHALL 降级为单机本地计数限流并记录告警日志，恢复后自动回切。

#### Scenario: 超限拒绝与恢复

- **WHEN** 应用 QPM 配置为 60，第 61 个请求在同一分钟内到达
- **THEN** 第 61 个请求返回 429 与 `rate_limit_exceeded`；下一分钟窗口请求恢复正常放行

### Requirement: 并发限制

系统 SHALL 按应用执行并发请求数限制（默认 10，应用可覆盖）；超过并发的请求立即返回 429，请求结束后并发额度即时释放。

#### Scenario: 并发超限

- **WHEN** 应用并发配置为 10，已有 10 个流式请求在途，第 11 个请求到达
- **THEN** 第 11 个请求返回 429；任一在途请求结束后新请求可被放行

### Requirement: Token 配额

系统 SHALL 按应用执行日/月 token 配额（独立生效，0 表示不限）：调用成功后按 total_tokens 累加，达到配额后该应用后续请求返回 403 `quota_exceeded` 并注明配额类型；管理台提升配额 SHALL 即时恢复；月配额跨月自动重置。

#### Scenario: 日配额耗尽

- **WHEN** 应用日配额 1,000,000 tokens 已用尽，新请求到达
- **THEN** 返回 403 `quota_exceeded`（message 注明日配额），管理台应用列表该应用配额进度条显示 100% 告警色

#### Scenario: 配额提升即时恢复

- **WHEN** 管理员将该应用日配额提升后保存
- **THEN** 该应用下一个请求即恢复放行

### Requirement: 配额计数持久与恢复

配额计数 SHALL 以 Redis 为实时真源，并每分钟落 MySQL checkpoint；Redis 计数数据丢失（如重启）后系统 SHALL 从 checkpoint 恢复计数，两者偏差以 checkpoint 为兜底。

#### Scenario: Redis 重启恢复

- **WHEN** Redis db4 被清空后网关重启
- **THEN** 配额预检依据 checkpoint 恢复的已用量继续执行，不会从 0 重新计费

### Requirement: 请求日志计量

系统 SHALL 对每次数据面调用（成功与失败）异步落一条请求日志：trace_id、应用、密钥、对外别名、实际渠道与上游模型、HTTP 状态、错误码、prompt/completion/total tokens、estimated 标记、TTFT、总延迟、重试次数、每跳尝试链（attempts）、脱敏截断的请求摘要、来源 IP。日志写入 MUST NOT 阻塞请求关键路径（异步微批）。

#### Scenario: 成功调用全字段可查

- **WHEN** 一次经容灾切换成功的调用结束
- **THEN** 日志新增一条记录，含最终渠道、切换后渠道链、tokens 与延迟，管理台日志详情以时间线展示 attempts 每一跳

#### Scenario: 失败调用同样留痕

- **WHEN** 容灾穷尽返回 502
- **THEN** 日志记录该次失败（渠道为空、错误码 all_channels_failed、完整 attempts 链）

#### Scenario: 摘要脱敏

- **WHEN** 请求 messages 中包含手机号/邮箱并开启摘要开关
- **THEN** 落库摘要中这些内容被脱敏（掩码），且摘要不超过 2KB 截断

### Requirement: 日聚合与成本估算

系统 SHALL 按应用 × 别名 × 渠道 × 日维度维护聚合统计：请求数、成功数、token 三元组与成本（成本 = Σ tokens × 当时模型单价快照）；每日凌晨 SHALL 从明细全量重算前一日聚合以纠偏，日聚合永久保留、明细保留 90 天（可配）并自动清理。

#### Scenario: 聚合与明细一致

- **WHEN** 管理台查询某日的用量统计
- **THEN** 图表数字与当日明细日志逐条求和一致（跑批纠偏后）

### Requirement: 管理操作审计

管理面全部写操作 SHALL 记录审计日志：操作者、动作、资源类型与 ID、变更前后快照（JSON）、IP 与时间，保留 1 年，管理台可分页查询。

#### Scenario: 敏感操作留痕

- **WHEN** 管理员禁用一个 API Key
- **THEN** 审计日志新增一条含操作前后状态的记录，可在审计页检索

### Requirement: 告警规则与通知

系统 SHALL 内置四类告警规则并在条件满足时生成站内通知：渠道连续失败（成功率窗口异常）、渠道余额异常（402 长拉黑）、应用配额用量 ≥ 80%、数据面错误率超阈值。通知中心 SHALL 提供未读红点、列表（时间/级别/对象/摘要）与单条已读/全部已读。

#### Scenario: 余额异常告警

- **WHEN** 某渠道触发 402 长拉黑
- **THEN** 通知中心生成一条"渠道余额异常"告警（含渠道名与建议动作），控制台侧边栏出现未读红点

#### Scenario: 配额预警

- **WHEN** 某应用日配额用量达到 80%
- **THEN** 生成配额预警通知（含应用名与当前用量百分比）

### Requirement: Playground 并发额度全路径释放

Playground 管理面调用 SHALL 在所有终结路径上释放并发额度：非流式成功、非流式失败、流式完成、流式异常、客户端断连——任一情形 MUST NOT 遗留未释放的并发计数（并发限制器为无 TTL 的确定性计数，遗留即永久占用）。

#### Scenario: 非流式成功释放

- **WHEN** Playground 非流式对话成功返回
- **THEN** 该调用的并发额度被释放，后续调用不受占用影响

#### Scenario: 连续调用不触达限额

- **WHEN** 对 Playground 连续发起超过其并发上限次数的非流式成功调用（如上限 10 次则连发 15 次）
- **THEN** 全部调用成功，无「concurrency limit exceeded」拒绝
