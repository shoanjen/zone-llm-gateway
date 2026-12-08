# 接口请求日志库改造设计（zone-log-platform × zone-llm-gateway）

- 日期：2026-12-01
- 状态：待 owner 批准
- 范围：zone-log-platform（存储 / 采集 / 查询 / 告警 / 文档）+ zone-llm-gateway（发射链路精简与审计退役）

## 意图与动机

zone-log-platform 的 ClickHouse 现为「三流三表」（`zlog.logs_diag` / `zlog.logs_access` / `zlog.logs_audit`，源自 init-log-platform design D4，按 logType 分流）。owner 两次裁决反转：

1. **只保留一张通用日志表**——动机是多项目接入的通用性：每个项目接入即用同一张表（appName 列做项目隔离），零 DDL、不为任何项目单独建业务表
2. **废除 logType 概念**——这张日志库专门用于**接口请求日志**，不区分（也不再有）access / audit / diag 等业务分类；领域埋点统一走 attrs 扩展

zone-llm-gateway 作为当前唯一接入方，定位随之收窄：**只向平台发射接口请求日志**（每次数据面调用的明细行）；管理面操作审计与配额预警的平台链路整体退役。

## 目标

1. 平台存储：zlog 库仅一张接口请求日志表（无 logType 列，无任何业务分类语义）
2. 采集：Vector 单 sink 直写该表（保留 at-least-once 语义），采集链路不含类型分流
3. 查询与可视化：console-api、Grafana 单表化，logType / stream 相关投影与统计全部移除
4. 网关：StructuredLogEmitter 只发接口请求日志行（行内不再携带 logType 字段）；审计链、配额预警发射、ZLOG_DIAG 通道全部移除
5. 网关夜间聚合纠偏（PlatformAccessQueryImpl）切单表查询

## 非目标

- 不改变数据面 `/v1/**` OpenAI 兼容契约
- 不改变网关配额硬限制逻辑（QPM / token 配额到达上限的拒绝行为）——只删「预警上报」
- 不为未来项目预留任何分类语义或特殊结构（额外场景埋点走 attrs，出现时再议）
- 不迁移三张旧表存量数据（合计 86 行 dev 数据，直接丢弃）

## 反目标（出现即视为失败）

- 隐性丢日志：Vector 的 disk buffer + checkpoint 至少一次语义不得回退
- 平台重新出现按项目或按类型的多表结构，或以任何形式复活 logType / 流分类概念
- 网关接口请求日志领域字段缺失（tokens / cost / latency / ttft / attempts 等必须保持完整）

## 已确认的关键后果（owner 知晓）

1. **管理面操作审计彻底无处落库**：网关 DB 落库此前已退役，平台 audit 流是唯一出口；本改造后管理面操作不再有任何留痕，控制台审计能力终止
2. Grafana 配额预警告警规则删除（quota_warning 事件随 diag 流消亡，不再产生）
3. 网关诊断日志不再进平台，只留本地 console + .log 文件（ZoneLog 回退 TEXT 格式）
4. 平台控制台的总览 / 趋势 / 应用清单中按 diag/access/audit 三分类的统计口径随之简化为单一接口请求日志口径；对外 API 契约中 stream 字段移除

## 方案取舍（Approaches）

整体路径唯一（单表 + 单 sink + 单表查询 + 网关发射收窄 + logType 概念废除），曾考虑的分叉点与裁决：

- **保留期**：方案 A（按类型条件 TTL 30/90/365，随 logType 一并失去意义）vs **方案 B：统一保留期 90 天（owner 选定）**
- **logType 列去留**：曾提议保留 logType 做行类型标识（适配未来多类型），owner 明确否决——该库只存接口请求日志，分类概念不留

随方案一并确定的裁量：Controller 上 20+ 处 `@Audited` 注解全部摘除，不留死注解；`zone.middleware.log.format: JSON` 删除（该 JSON 格式仅服务于已删除的 diag 采集通道，回退 TEXT）；表名 `zlog.api_logs`（语义 = 接口请求日志，builder 可在实现时与 owner 确认微调）。

## 设计细节（builder 依据）

### 平台侧 zone-log-platform

1. `infra/clickhouse/schema.sql`：三表 → 单表 `zlog.api_logs`。列结构 = 通用基础列（time / appName / hostIp / env / level / traceId / reqId / class / method / code / message / exception / attrs + 三个 tokenbf 索引），**无 logType 列**；MergeTree，`PARTITION BY toYYYYMM(time)`，`ORDER BY (appName, time, traceId)`，`TTL time + INTERVAL 90 DAY DELETE`；头部注释登记 2026-12-01 两项 owner 裁决（三表合一、定位为接口请求日志库）
2. `infra/vector/vector.toml`：删 `[transforms.route]` 与三个 sink → 单 sink 直写 `zlog.api_logs`；parse 段 VRL 同步删除 logType 相关逻辑（缺省值、文件名兜底、显式字段优先），TEXT / RAW 兜底与 attrs 扩展字段分离逻辑保留
3. `console-api`：
   - `PipelineGrammar`：单表源常量（三表 UNION 改 `FROM zlog.api_logs`，改名 `LOG_SOURCE`）；`LOG_PROJECTION` 移除 `logType AS stream`；`COLUMN_MAP` 移除 stream / logType 映射与相关错误提示
   - `JdbcLogQueryGateway`：`apps()` 移除按类型 countIf（只留总量）；`overview()` 成功率口径改为全表 countIf(code='200')；`trend()` 由三序列改单序列
   - 领域值对象同步：`LogRow.stream`、`AppStat` 分类计数、`TrendData` 三序列、`OverviewStats` 相应字段移除
   - **对外 API 契约变化**：stream 字段移除、趋势/总览结构简化 → console-ui 前端同步盘点（stream 列渲染、三序列趋势图改单序列）
4. `infra/grafana`：`dashboards/zlog-search.json` 全部 rawSql 改查 zlog.api_logs、按类型分面板合并为单一视图；`provisioning/alerting/access-error-rate.yaml` 改单表（level 过滤语义不变）；删除 `provisioning/alerting/quota-warning.yaml`
5. `docs/01-接入规范.md`：存储模型章节改「接口请求日志库单表」表述；删除 access/audit/diag 三流映射与 logType 语义章节；保留期统一 90 天；接入形态按定位收窄——「接入方仅发射接口请求行，诊断/审计日志留本地不上平台」，RAW/TEXT 兜底机制保留为防丢网、不作为接入形态
6. `openspec/` 规格基线：按平台仓既有 OpenSpec 惯例出 spec delta，更新 `log-storage` / `log-ingestion` / `log-retrieval` 三份基线（「三流分表、按 logType 分流」→「单表接口请求日志库、无类型概念」），随本批次归档，作为平台侧验收依据
7. 运行时切换（时序：**先网关重部署、后平台切存储**）：平台侧 DROP 三张旧表 → 执行新 schema.sql → 重启 zlog-vector 容器 → 冒烟验证；切换窗口内 vector disk buffer 积压自愈，at-least-once 重复由查询端 LIMIT 1 BY traceId 兜底
8. 平台 AGENTS.md 登记本批次裁决

### 网关侧 zone-llm-gateway

1. `StructuredLogEmitter`：删 `emitAudit` / `emitQuotaWarning`，保留 `emitAccess`；发射行与 `base()` 移除 logType 字段；javadoc 更新为「接口请求日志发射器」
2. 删 `PlatformEventPublisher`（domain 防腐 SPI，含 AuditLine / QuotaWarningLine record）与 `PlatformEventPublisherImpl`（含 Redis SETNX 去重、本地降级 Map）
3. 审计链整体退役：删 `AdminAuditAspect`、`Audited` 注解、`AuditContext`（service/manager）、全部 Controller `@Audited` 注解（约 20+ 处）、应用服务层 `AuditContext.holdBefore()` 调用点
4. `DataPlanePipelineServiceImpl`：删 `platformEvents` 依赖、`emitQuotaWarningIfNeeded` 方法及两处调用
5. `logback-spring.xml`：删 `ZLOG_DIAG_FILE` / `ZLOG_DIAG_ASYNC` appender 与 root 引用；`ZLOG_STRUCTURED` 通道保留（只承载接口请求日志，logs/zone-llm-gateway.jsonl 文件名不变）
6. `application.yml`：删 `zone.middleware.log.format: JSON`（三 profile 一并核查）
7. `GatewayProperties`：删 `platform.quotaWarnDedupeTtlSec`；`chHttpUrl / chUser / chPassword` 保留（聚合纠偏仍用）
8. `PlatformAccessQueryImpl`：SQL 由 `FROM zlog.logs_access` → `FROM zlog.api_logs`（无 logType 过滤）；traceId 去重（LIMIT 1 BY）语义不变
9. 测试同步：`StructuredLogEmitterTest`（删 audit/quota/publisher 用例、去 logType 断言）、`MeterAndAggregationTest`、`DataPlaneIntegrationTest`、`DataPlanePipelineServiceImpl` 配额预警相关用例；mvn test 全量绿
10. 网关 AGENTS.md 登记本批次

### 验收标准

- ClickHouse zlog 库仅 `api_logs` 一张表且无 logType 列；触发一次真实数据面调用后接口请求日志行落库（attrs 含 tokens / cost / attempts 等领域字段）
- console-api 日志搜索 / 分析 / 应用清单 / 总览趋势四类查询在单表上全部可用，API 契约无 stream 残留；console-ui 对应视图正常渲染
- 平台仓 openspec 三份基线（log-storage / log-ingestion / log-retrieval）完成 delta 更新并归档，与实现行为一致
- 网关 mvn test 全量绿；管理面写操作不再产生审计行；发射行 JSON 无 logType 键
- 网关启动日志无 ZLOG_DIAG 残留；本地诊断 .log 恢复 TEXT 格式；e2e 链路不回归

## 留给 builder 的裁量

- 测试用例的删留细节与断言写法
- Grafana dashboard JSON 面板合并的最小 diff 改法
- console-ui 前端 stream / 三序列趋势的最小改动方式
- 两仓库文档登记的具体措辞与篇幅
