# Design · zone-log-adoption

## Context

zone-middleware-log 已落位但门面零使用：15 处 `@Slf4j`；数据面 `DataPlaneAuthService.authenticate`/`ChatCompletionController.chat`/`ModelsController` 存在手工 `MDC.put`/`MDC.remove` traceId 样板，与 Trace Filter（已开启，`/*` 全路径绑定/清理/回写）职责交错。业务 traceId = ULID（TraceIds.next()），与 `gw_request_log.trace_id` 同源——这是日志与请求日志互查的关键语义。动机见 proposal.md。

## Goals / Non-Goals

**Goals:**

- 15 处门面替换，主代码日志面合规（手册 §6.7）
- 业务 traceId 覆盖式绑定语义显式化（注释 + 移除手工 remove）
- 日志能力零弱化（级别/内容/脱敏保持）

**Non-Goals:**

- 不切 JSON 日志格式、不动 zone.middleware.log.* 配置
- 不改数据面错误体 trace_id 来源（GatewayException 携带，与 MDC 无关）
- 不迁移 test 域日志

## Decisions

### D1 门面映射规则

`log.info(fmt, args)` → `ZoneLog.info(类 SimpleName, 方法名, fmt, args)`；`log.warn/error` 同型。异常堆栈：实施首日 `javap` 核对 ZoneLog 是否有 `(类, 方法, 消息, Throwable)` 重载——有则直接用；无则消息串拼接 `e.toString()`（首行摘要），堆栈细节依赖 MDC traceId 检索服务端既有输出。方法名锚点对 lambda/私有方法取外层方法名，不逐行标注（锚点粒度=方法级）。

### D2 业务 traceId 双轨语义（本变更的核心澄清）

```
Trace Filter（zone-middleware-web，/* 全路径）
  入站：读 Zone-Trace-Id 头或生成默认值 → MDC traceId
业务覆盖（仅数据面鉴权链）
  authenticate()：MDC.put("traceId", ULID)   ← 覆盖 Filter 默认值
  语义：日志 traceId 对齐 gw_request_log.trace_id（业务链路互查）
  出站：Filter finally 统一 MDC.clear（手工 remove 删除）
管理面
  无业务覆盖 → 日志 traceId = Filter 透传/生成值（响应头同值）
```

保留 `MDC.put` 两处（authenticate + chat 重入保护），删除 `MDC.remove` 三处（chat finally、ModelsController 辅助清理），并补一行覆盖语义注释。归因不变性验收：`gw_request_log.trace_id` 与同期日志 traceId 一致。

### D3 替换批次（小步全绿）

按模块推进：common → service → infrastructure → web；每批替换后 `mvn test -pl <模块>` 绿再下一批。MetCollector/RateLimitRepositoryImpl 等高频日志（队列丢弃告警、降级告警）逐条核对内容不变。

### D4 不引入 ZoneLog 的位置

test 域继续 @Slf4j（测试断言可读性优先）；`BootStrap` 启动横幅类输出维持 Spring 默认。静态工具类（TraceIds 等）无日志。

## Risks / Trade-offs

- [ZoneLog 无 throwable 重载] → 实施首日核对（D1 预案：首行摘要拼接）
- [高频日志替换引入格式笔误（{} 占位与参数错位）] → 逐条核对 + 治理日志内容保持 Scenario 验收（触发一次限流降级/拉黑比对）
- [Filter 与业务绑定顺序假设失效（Filter 晚于业务绑定）] → Filter 为 Servlet Filter、业务在 Controller/服务层，顺序由容器保证；集成测试跑一次数据面请求验证日志 ULID 与落库一致

## Migration Plan

1. 调用点清单（15 文件 × 方法映射表，tasks 1.1 产出）
2. 分模块替换 + 每批测试绿
3. MDC 语义显式化（删 remove、注释放 put）
4. 验收：启动 zone-log 关键字、数据面请求日志 ULID 互查、治理日志内容比对

## Open Questions

（无——重载形态实施首日核对即可，不影响方案。）
