# 任务交接：通用日志表改造（super-spec 流程进行中）

- 交接日期：2026-12-05
- 用途：供 owner 在其他 agent 工具中继续本任务；接手方先读本文，再读设计文档
- 状态：**设计文档待 owner 批准**；未动任何生产代码与运行时

## 任务一句话

zone-log-platform 的 ClickHouse 由「三流三表」合并为一张**接口请求日志库**单表（废除 logType 概念）；zone-llm-gateway 作为唯一接入方只向平台发射接口请求日志，管理面审计链与配额预警链路整体退役。

## 流程状态（super-spec 融合流程）

- ✅ 已完成：依赖安装（spec-kit CLI + superpowers 技能）、头脑风暴（根因探查 + 方案取舍）、设计文档撰写、独立 builder check 评审（一致性通过，3 个问题已裁决回填）
- ⏸️ 当前卡点：设计文档待批准 → 批准后进入 spec-kit 阶段：constitution → specify → clarify → plan → tasks → implement（TDD）
- ⚠️ 此前一次抢跑执行（未走流程直接改代码）已**逐字完整还原**，两仓工作区与改动前一致

## 权威决策记录（owner 已拍板，接手方不得重开）

1. 只保留一张通用日志表，**废除 logType 概念**——该库专门存接口请求日志，与 access/audit/diag 业务分类无关
2. 表名 `zlog.api_logs`（builder 可与 owner 确认微调）；TTL **统一 90 天**（方案 B，否决了按类型条件 TTL）
3. 网关只发接口请求日志行（行内无 logType 键）
4. 管理面操作审计**彻底退役**（owner 明确知晓后果：审计无处落库，控制台审计能力终止）
5. Grafana quota-warning 告警规则删除；Controller `@Audited` 注解全部摘除不留死注解；`zone.middleware.log.format: JSON` 删除回退 TEXT
6. 接入形态收窄：接入方只发接口请求行，诊断/审计日志留本地；RAW/TEXT 兜底机制保留为防丢网，不作为接入形态
7. 切换时序：**先重部署网关、后切平台存储**；窗口内 vector disk buffer 积压自愈，重复由查询端 LIMIT 1 BY traceId 兜底
8. 平台仓 openspec 按其既有惯例出 spec delta，更新 log-storage / log-ingestion / log-retrieval 三份基线并归档，作为平台侧验收依据
9. 存量三表 86 行 dev 数据直接丢弃

## 关键产物路径

| 产物 | 路径 |
|---|---|
| 设计文档（待批准，主要输入） | `zone-llm-gateway/docs/superpowers/specs/2026-12-01-universal-log-table-design.md`（含平台侧 8 步 + 网关侧 10 步落地细节 + 验收标准 + 反目标红线） |
| spec-kit 脚手架 | `zone-llm-gateway/.specify/` + `zone-llm-gateway/.claude/skills/speckit-*`（9 个技能：constitution/specify/clarify/plan/tasks/analyze/checklist/implement/converge，任何 agent 工具按 SKILL.md 内容直接执行即可） |
| specify CLI | uv 全局安装：`specify 1.4.6.dev0`（`uv tool install specify-cli --from <本地源码>` 已验证可用） |
| superpowers 技能 ×6 | 装在 `~/.qoder-cn/skills/`（Qoder 目录）；其他工具需重装到各自技能目录（源：github.com/obra/superpowers，取 brainstorming / test-driven-development / systematic-debugging / verification-before-completion / requesting-code-review / finishing-a-development-branch 六个） |
| 网关仓 openspec 备份 | `~/Projects/openspec-backup-20261201.zip`（159 文件，含 11-29 migrate-logging-to-platform 归档与 platform-log-emission 新规格） |

## 代码锚点（探查已确认的事实）

- 网关发射器：`server/zone-llm-gateway-infrastructure/.../infrastructure/log/StructuredLogEmitter.java`（emitAccess/emitAudit/emitQuotaWarning 三方法；经 logger `ZLOG_STRUCTURED` 写 `logs/zone-llm-gateway.jsonl`）
- 网关事件桥：同包 `PlatformEventPublisherImpl.java`（audit 直发；quota warning Redis SETNX 去重，键 `lg:qw:{appId}:{type}`）
- 审计链：`server/zone-llm-gateway-web/.../web/audit/AdminAuditAspect.java` + `Audited` 注解（20+ Controller 处）+ `AuditContext`（service/manager，holdBefore/pollBefore）→ domain `PlatformEventPublisher` SPI
- 配额预警发射：`DataPlanePipelineServiceImpl.emitQuotaWarningIfNeeded`（两处调用）
- 网关聚合纠偏：`infrastructure/gateway/PlatformAccessQueryImpl.java`（ClickHouse HTTP 127.0.0.1:4703，现查 `zlog.logs_access`，凭据 GatewayProperties.platform.ch*，密码源自根 `.env`）
- logback：`zone-llm-gateway-bootstrap/src/main/resources/logback-spring.xml`（ZLOG_STRUCTURED 通道保留；ZLOG_DIAG 通道待删）
- 平台采集：`infra/vector/vector.toml`（parse VRL + route 分流 + 三 sink）；平台查询：`console-api/.../grammar/PipelineGrammar.java`（INNER_UNION 三表 UNION）+ `infrastructure/gateway/JdbcLogQueryGateway.java`（10 处引用）
- 平台 Grafana：`infra/grafana/dashboards/zlog-search.json`（三表 rawSql）+ `provisioning/alerting/{access-error-rate,quota-warning}.yaml`
- 平台规格基线：`zone-log-platform/openspec/specs/{log-storage,log-ingestion,log-retrieval}/spec.md`（与目标行为矛盾，待 spec delta）

## 仓库与环境现状

- **zone-llm-gateway**：git 仓（master，仅 1 个初始化提交，大量历史批次未提交变更属正常状态）；openspec/ 已删除；`.specify/` 已 init（--integration claude）
- **zone-log-platform**：**无 git 仓**（改动无法版本回滚，动手前注意保存现场）；openspec/ 体系在用；当前工作区干净
- **ClickHouse 运行时未动**：zlog 库仍为 logs_diag(59 行)/logs_access(16 行)/logs_audit(11 行)；HTTP 127.0.0.1:4703（容器 zlog-clickhouse，密码读 `~/Projects/.env` 的 `CLICKHOUSE_PASSWORD`，勿回显）；相关容器：zlog-vector / zlog-grafana / zlog-console-api(8220) / zlog-console-web(5216)
- 中间件基线：MySQL 3306（库 zone_llm_gateway / nacos_config）、Redis 6379 db4、Nacos 8848；网关端口 8215 / 控制台 5209

## 下一步（按序）

1. owner 批准设计文档（或先修订）
2. `/speckit-constitution` 建项目章程（一次性；可从两仓 AGENTS.md 提炼）
3. `/speckit-specify` 写规格 → `/speckit-clarify` 澄清 → `/speckit-plan` 技术方案 → `/speckit-tasks` 任务分解
4. `/speckit-implement` 按 TDD 实施（superpowers test-driven-development 技能）；遇 bug 用 systematic-debugging；完成前 verification-before-completion → requesting-code-review → finishing-a-development-branch
5. 验收按设计文档「验收标准」节逐条执行（含真实数据面调用冒烟、console 四类查询、mvn test 全绿、openspec 基线一致）

## 注意事项

- 设计文档「留给 builder 的裁量」清单有效：测试删留细节、Grafana 面板最小 diff、console-ui stream 改法、文档措辞
- 反目标红线：不得复活 logType / 多表分类；不得回退 Vector at-least-once 语义；网关接口请求日志领域字段（tokens/cost/latency/ttft/attempts）必须完整
- 数据面 `/v1/**` OpenAI 兼容契约与网关配额硬限制逻辑不得受影响
