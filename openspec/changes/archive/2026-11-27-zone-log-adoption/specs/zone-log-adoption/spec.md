# Spec Delta · zone-log-adoption

## Purpose

统一管理面与数据面的日志门面与链路标识语义：业务日志统一经二方包 ZoneLog 输出，业务 traceId 的 MDC 绑定语义显式化（覆盖式绑定串联业务链路，清理归 Trace Filter）。

## ADDED Requirements

### Requirement: ZoneLog 门面统一埋点

全部主代码业务日志 SHALL 经 `ZoneLog.info/warn/error(类名, 方法名, 消息, 参数…)` 门面输出并携带类名/方法名锚点；主代码 SHALL NOT 新增 `@Slf4j`/`LoggerFactory` 直用（test 域不受此限）。日志级别与消息内容的既有语义 SHALL 保持（error 仍可按服务端日志检索定位问题）。

#### Scenario: 门面替换完整

- **WHEN** 对主代码做日志面自查（grep `@Slf4j`、`LoggerFactory.getLogger`）
- **THEN** 主代码零命中（test 域除外），全部经 ZoneLog 输出且日志内容与替换前语义一致

#### Scenario: 错误日志仍可定位

- **WHEN** 数据面发生未预期异常或渠道连续失败
- **THEN** error 日志经 ZoneLog 输出，含类名/方法名锚点与原有诊断信息（含状态码/渠道标识等）

### Requirement: 链路标识绑定语义

业务 traceId（ULID，与 `gw_request_log.trace_id` 同源）SHALL 由数据面鉴权链写入 MDC（覆盖 Trace Filter 生成的默认值），使日志 traceId 与请求日志业务链路可关联；MDC 清理 SHALL 统一由 Trace Filter 出口完成，业务代码 SHALL NOT 手工调用 `MDC.remove`。管理面 SHALL 直接使用 Trace Filter 绑定的 traceId（无业务 trace 覆盖语义）。日志门面输出 SHALL 自动携带该 traceId（ZoneLog includeTraceId）。

#### Scenario: 数据面日志与请求日志可关联

- **WHEN** 一次数据面调用完成（gw_request_log 落库 trace_id=ULID）
- **THEN** 该请求期间的业务日志行携带同一 ULID 作为 traceId，可互查定位

#### Scenario: 手工清理清零

- **WHEN** 对主代码做 MDC 自查（grep `MDC.remove`）
- **THEN** 零命中；`MDC.put` 仅存于数据面鉴权链并带覆盖语义注释

#### Scenario: 管理面默认链路

- **WHEN** 管理面请求进入（携带或未携带 Zone-Trace-Id 头）
- **THEN** 日志 traceId 为 Trace Filter 透传/生成的值，响应头回写一致

### Requirement: 日志语义保持

迁移 SHALL NOT 弱化日志能力：脱敏口径（SensitiveMasker 于入日志前处理）保持、压测/告警相关日志（限流降级、配额恢复、拉黑/长拉黑）保持既有内容与级别、`zone.middleware.log.*` 格式键保持默认 TEXT。

#### Scenario: 治理日志内容保持

- **WHEN** Redis 不可用触发限流降级或 402 触发长拉黑
- **THEN** 日志级别（error/warn/info）与关键内容（key 口径、渠道标识、TTL）与迁移前一致
