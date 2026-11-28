# Proposal · zone-log-adoption

## Why

zone-middleware-log 依赖已按手册落位（service/web 模块已声明），但 `ZoneLog` 门面**零使用**——15 处类保持 `@Slf4j` 手工日志，与二方包规范（接入手册 §6.7「日志用 ZoneLog 门面」）存在差距；同时数据面三处手工 `MDC.put/remove("traceId")` 样板与已开启的 Trace Filter（`trace-filter-enabled: true`）职责交错但语义未显式化（业务 traceId 覆盖 Filter 默认值以串联 gw_request_log——这一关键语义只存在于实现细节里，无文档）。这是重构（refactor-ddd-boot-alignment）的任务漏项，非刻意决策。

## What Changes

- 15 处 `@Slf4j`/`log.x` 调用 → `ZoneLog.info/warn/error("类名", "方法名", "消息 {}", 参数…)` 门面（级别/消息内容/脱敏口径 SensitiveMasker 全部保持）
- 数据面业务 traceId 的 MDC 绑定语义显式化：`authenticate`/`chat` 处的绑定**保留**（覆盖 Filter 默认值，使日志 traceId 与 `gw_request_log.trace_id` 业务链路可关联——ULID 口径），清理点交给 Trace Filter 出口统一处理、删除手工 `MDC.remove`；管理面/基建类无手工 MDC，维持 Filter 语义
- `zone.middleware.log.*` 格式键保持默认（TEXT 格式、appName/env/traceId 自动携带），不新开 JSON
- 无接口契约变化；启动三关键字 `zone-log enabled` 已生效不受影响

## Capabilities

### New Capabilities

- `zone-log-adoption`: 日志门面契约——业务日志统一经 ZoneLog 输出（类名/方法名锚点）、链路标识绑定语义（业务 trace 覆盖式绑定 + Filter 出口清理）、日志语义保持。

### Modified Capabilities

（无——纯日志面改造，不改任何接口行为；数据面错误体 trace_id 来源为 GatewayException 携带值，不变。）

## Impact

- 六模块全部主代码日志调用点（机械替换，~15 文件）；test 域不受限（可继续 @Slf4j）
- 手工 `MDC.remove` 删除 3 处、`MDC.put` 保留 2 处并补语义注释
- 风险极低：日志格式经 zone-log 关键字与 traceId 检索演示验收
