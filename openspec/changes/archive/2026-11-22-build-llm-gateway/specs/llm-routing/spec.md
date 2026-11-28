# Spec Delta · llm-routing

## Purpose

以配置驱动的方式管理上游渠道、渠道模型与对外路由别名，并对外别名提供按优先级/权重的候选选择、失败自动容灾、渠道拉黑与恢复、健康探测与 mock 故障注入能力。

## ADDED Requirements

### Requirement: 路由候选选择

系统 SHALL 将对外模型别名映射为有序候选列表（渠道 × 上游模型 × priority × weight × degraded 标记），按 priority 升序尝试；同 priority 内按 weight 加权随机分流。被拉黑、禁用、待配置的渠道 MUST 被跳过；全部候选被跳过时 SHALL 对黑名单网开一面重试一次（并标记降级重试）。

#### Scenario: 高优先级可用时优先选中

- **WHEN** 别名候选链 [A(priority=100), B(priority=200)]，A 渠道健康
- **THEN** 请求由 A 服务，`X-Gw-Channel` 为 A

#### Scenario: 同优先级加权分流

- **WHEN** 同 priority 存在 weight=100 与 weight=300 的两个候选且均健康
- **THEN** 多次请求中两候选被选中比例约为 1:3

### Requirement: 失败自动容灾

数据面调用失败时系统 SHALL 按错误分类决定切换：401/402/403/429/5xx/连接错误/超时为可重试类，自动切换下一候选（单请求最多切换 `max_failover` 个，默认 3）；400/413/422 客户端语义错误 MUST NOT 切换，直接返回。候选穷尽 SHALL 返回 502 `all_channels_failed`，错误体与日志完整记录每一跳尝试结果。

#### Scenario: 上游限流自动切换

- **WHEN** 候选 A 返回 429，候选 B 正常
- **THEN** 请求由 B 成功返回，`X-Gw-Channel` 为 B，日志 retried=1 且 attempts 记录 A 的失败原因与耗时

#### Scenario: 客户端参数错误不切换

- **WHEN** 请求体缺少 messages 导致上游返回 400
- **THEN** 网关不尝试其他候选，直接透传 400 错误语义

#### Scenario: 候选穷尽

- **WHEN** 容灾链全部候选失败（如全部注入 402）
- **THEN** 返回 502 `all_channels_failed`，错误信息注明最后一跳渠道与原因，日志 attempts_json 含全部跳次

### Requirement: 渠道拉黑与恢复

渠道失败时系统 SHALL 将其写入 Redis 黑名单（默认 TTL 60 秒），TTL 内新请求直接跳过该渠道；TTL 过后自动恢复参与路由。余额类错误（402）连续 3 次 SHALL 触发 10 分钟长拉黑。黑名单剩余时间 SHALL 在管理台可见。

#### Scenario: 拉黑期内跳过

- **WHEN** 渠道 A 因 429 被拉黑，新请求到达别名路由
- **THEN** A 被直接跳过，不产生对 A 的上游调用

#### Scenario: TTL 过期恢复

- **WHEN** A 的黑名单 TTL 过期后新请求到达
- **THEN** A 重新参与候选选择；若成功则健康状态恢复为在线

#### Scenario: 余额耗尽长拉黑

- **WHEN** 渠道在窗口内连续 3 次返回 402
- **THEN** 该渠道被拉黑 10 分钟，管理台健康面板显示"余额异常"与剩余时间，并触发告警

### Requirement: 渠道健康探测

管理台 SHALL 支持对单个渠道手动探测（轻量对话请求）与批量探测，返回在线/离线与耗时；凭据缺失（ENV_REF 变量不存在）的渠道 SHALL 显示"待配置"且 MUST NOT 参与路由。

#### Scenario: 手动探测

- **WHEN** 管理员对启用渠道点击"探测"
- **THEN** 返回在线/离线与响应耗时，结果更新渠道健康面板

#### Scenario: 待配置渠道隔离

- **WHEN** 渠道凭据引用的环境变量在进程中不存在
- **THEN** 渠道标记待配置，路由选择跳过该渠道全部候选，管理台可明确区分该状态

### Requirement: Mock 渠道故障注入

provider=mock 的渠道 SHALL 不发起真实网络调用，按渠道配置模拟行为：分块间隔（chunkIntervalMs）、总 token 数、失败率（failRate）与失败码（failCode，支持 402/429/500/超时），用于容灾演示、联调与压测，MUST NOT 消耗真实额度。

#### Scenario: 稳定复现容灾

- **WHEN** mock 渠道配置 failRate=1.0 且 failCode=429 并作为别名主候选，后备候选为真实渠道
- **THEN** 每次请求稳定地在 mock 渠道上失败并自动切换至后备成功，全过程可在日志 attempts 时间线观察

#### Scenario: 模拟流式节奏

- **WHEN** mock 渠道配置 chunkIntervalMs=100、totalTokens=50
- **THEN** 客户端以约 100ms 间隔收到增量帧，累计 usage 接近 50 tokens

### Requirement: 配置热生效

渠道、模型、路由（含候选顺序与权重）的管理台变更 SHALL 在 5 秒内对数据面与 `/v1/models` 生效，无需重启网关。

#### Scenario: 路由变更即时生效

- **WHEN** 管理员为别名新增一个最高优先级候选并保存
- **THEN** 5 秒内新请求按新候选链路由，且 `/v1/models` 输出同步反映启用状态变化
