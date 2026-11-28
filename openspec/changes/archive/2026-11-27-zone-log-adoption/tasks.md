# Tasks · zone-log-adoption

> 行为保持型变更：每批替换后 `mvn test -pl <模块>` 全绿；全部完成后 `mvn clean test` 一次全量。

## 1. 清单与首日核对

- [x] 1.1 调用点清单：15 个文件 × 方法级映射表（现 log 调用 → ZoneLog 目标签名），记录到本变更 design 附录或临时笔记（不落 docs）
- [x] 1.2 `javap` 核对 ZoneLog 重载形态（含 Throwable 参数与否），确定异常日志替换写法（design D1 预案）

## 2. 分模块门面替换

- [x] 2.1 common 模块替换（如有日志调用）+ `mvn test -pl zone-llm-gateway-common` 绿
- [x] 2.2 service 模块替换（AdminAuthAppService/Route/App/Provider 服务、DataPlaneAuthService、FailoverEngine、DataPlanePipelineService）+ 单测绿
- [x] 2.3 infrastructure 模块替换（RateLimit/Quota/Blacklist/ChannelHealth 仓储、MeterCollector、AggregationService、AlertEvaluator、CredentialResolver/RootEnvWriter/上游适配）+ 单测绿；治理日志（限流降级/配额恢复/拉黑/队列丢弃）内容逐条比对不变
- [x] 2.4 web/bootstrap 模块替换（12 控制器 advice/AdminAuditAspect/DataPlaneExceptionHandler/PlaygroundController）+ 单测绿

## 3. MDC 语义显式化

- [x] 3.1 删除手工 `MDC.remove`（ChatCompletionController.chat finally、ModelsController 辅助清理等 3 处），`MDC.put` 保留两处并补覆盖语义注释（design D2）；验证 grep `MDC.remove` 主代码零命中
- [x] 3.2 DataPlaneExceptionHandler 的 `MDC.get("traceId")` 兜底读取核对（保留——读取非绑定，语义不变）

## 4. 验收

- [x] 4.1 `mvn clean test` 全绿（170 用例零回归）
- [x] 4.2 启动验证：`zone-log enabled` 三关键字命中；发起一次数据面调用（mock 或真实渠道），核对日志行 traceId（ULID）与 `gw_request_log.trace_id` 一致（互查通过）；管理面一次请求核对日志 traceId 与响应头 Zone-Trace-Id 一致
- [x] 4.3 spec 逐 Scenario 验收记录 verification.md（门面清零/互查/手工清理清零/治理日志内容保持）
- [x] 4.4 memory 更新（B 变更交付状态）

## Workflow follow-up（归档阶段）

- /openspec-verify-change 复核 → /openspec-archive-change（zone-log-adoption 落 openspec/specs/）
