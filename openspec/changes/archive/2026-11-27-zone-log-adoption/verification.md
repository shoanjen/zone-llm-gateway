# Verification · zone-log-adoption

> 验收时间：2026-11-23 · 基线：迁移前 170 测试全绿（重构 refactor-ddd-boot-alignment 交付态）

## 一、迁移完整性（spec「ZoneLog 门面统一埋点」）

| 检查 | 结果 |
|---|---|
| `@Slf4j` 主代码残留 | **0**（grep 全模块） |
| `LoggerFactory` 主代码残留 | **0**（含内联一次性 logger——AdminAuthInterceptor） |
| ZoneLog 门面调用落地 | **25 处**（common 1 / service 1 / infrastructure 19 / web 2 / interceptor 2） |
| 注解清退 | 5 个仅注解未调用的类（ChannelAdminService/DataPlanePipelineService/FailoverEngine/ChatCompletionController/PlaygroundController）摘除 @Slf4j |
| 全量回归 | `mvn clean test` **170 用例全绿**（common 19/domain 36/infra 56/service 40/web 4/bootstrap 15） |

错误日志走 `ZoneLog.error(类, 方法, 消息, Throwable)` 重载（DataPlaneExceptionHandler.handleUnknown 堆栈完整保留）。

## 二、链路标识绑定语义（spec「链路标识绑定语义」双场景实证）

**场景：数据面日志与请求日志可关联** ✅
构造「429 首跳 + 健康候选」容灾请求（zlog-429 → mock-01）：请求 200（retried=1），
- `gw_request_log.trace_id = 01M8465PJM1AGXV5KQR1GGP9NQ`
- 日志互查命中 1 行：`BlacklistRepositoryImpl : zone-llm-gateway | dev | 01M8465PJM1AGXV5KQR1GGP9NQ | r-… | …blacklist | 渠道 104 拉黑 60s 原因=rate_limited`
- 日志 traceId（ULID）与请求日志同源 ✅

**场景：手工清理清零** ✅ `MDC.remove` 主代码 0 处（ChatCompletionController finally / ModelsController MDC_CLEAN 已删，清理归 Trace Filter 出口）；`MDC.put` 保留 2 处并带覆盖语义注释。

**场景：管理面默认链路** ✅ 携带 `Zone-Trace-Id: t-zlog-demo-1234` 入站 → 响应头原样回写 → 同请求内 ZoneLog 输出 2 行携带同一值（RootEnvWriter.write / ProviderAdminService.writeApiKey）。

## 三、日志语义保持（spec「日志语义保持」）

- 治理日志内容与级别逐条保持（限流降级 error / 配额恢复 info / 拉黑 info / 队列丢弃 warn / 健康熔断 warn）——单测触发路径输出比对一致（infra 56 用例含上述路径）
- 脱敏口径不变（SensitiveMasker 于入日志前处理）
- `zone.middleware.log.*` 默认 TEXT 格式不变；启动三关键字 `zone-log enabled` 命中

## 四、实施偏差记录（design 附录）

1. **common 模块补声明 zone-middleware-log**：design D4 原假设「静态工具类无日志」不成立（AesGcm.resolveMasterKey 有 1 条生产安全 WARN）。按模板惯例（共享基础能力统一 common 声明、下游传递获得）落位，无 ArchUnit/域纯净违规；service/web 既有显式声明保持。
2. **迁移面 19 文件 > tasks 预估 15**：4 个文件为「仅注解未调用」（摘除即合规）+ LoggerFactory 直用形态 2 文件（OpenAiCompatUpstream/CredentialResolver）+ 内联 logger 1 处（AdminAuthInterceptor）。
3. **数据面 try/finally 拆除**：ChatCompletionController 的 try 唯一子句是 MDC.remove finally，删除后拆除空 try 包装（行为等价）。

## 五、测试数据清理

验收产生的 zlog-* 渠道/路由/模型/密钥/厂商及根 .env 的 `ZLOG_TEST_KEY` 行已全部清理（复核 0 残留）。
