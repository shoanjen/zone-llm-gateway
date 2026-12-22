# Phase 0 Research: 管理操作审计（批 4）

**Feature**: specs/006-operation-audit | **Date**: 2026-12-22

代码事实基线：`web/audit/Audited.java` 注解存活（action/resourceType/resourceIdField，语义=切面取返回 data），批 1 六类资源 24 处标注、批 2/3a 五控制器约 31 写端点零标注；旧 `AdminAuditAspect`/`AuditContext`/`gw_audit_log` 已随 12-05 日志迁移整体删除（V2）；`Metering` 配置块（batchSize/flushIntervalMs/rejectLinesPerSecond）与 `MeteringRepository.droppedCount→MonitorAppServiceImpl` 计数暴露为可同构复刻的成熟模式；`ActorContextHolder`/`ZoneSecurityContext(AdminPrincipal)` 供真实操作者；`ZoneTraceContext` 双标识齐备；Flyway 现至 V5（批 3b）。

## D1 写入链路：切面 → `AuditSink` 端口 → infra 微批队列（MeterCollector 同构）

**Decision**: web 层重建 `AuditAspect`（拦截 `@Audited`，**环绕返回后**记成功/异常记失败，序列化入参（掩码后）+ 返回 data（截断）+ ActorContext/trace/ip）→ `domain/gateway/AuditSink` 端口 → `infra/audit/AuditRecorderImpl`：有界内存队列（默认 2,000）+ 每秒/每批微批落 `gw_admin_audit`，丢弃计数经 `MonitorAppServiceImpl` 快照暴露（`droppedAudits` 新计数，同 `meterDropped` 模式）。

**Rationale**: 切面是覆盖面不靠人自觉的唯一机制（24 存量标注即刻复活）；有界异步守住 FR-004「业务不因审计失败而失败」与 SC-004 延迟红线；「微批+丢弃计数」完全复刻 MeterCollector 既定形态（含 flush/stop 排空语义），团队零新心智。

**Alternatives considered**: 同步直写——审计库抖动拖垮管理面且违 FR-004 → 拒绝；服务内手工埋点——覆盖面靠人记忆必漏（违 FR-011 对账精神）→ 拒绝；AOP 落 service 层——@Audited 标在 Controller（动作语义=一次管理操作），下移错位 → 拒绝。

## D2 掩码：字段名黑名单 + 值形态双层，序列化单点

**Decision**: `infra/audit/AuditMasker`（或 web 序列化前）：① 字段名黑名单（不区分大小写包含）：`password/plaintext/secret/token/credential/keyHash/salt/apikey/chPassword/envKey…`→ 整值 `••••`；② 值形态正则：`sk-llm-[0-9a-f]{32}` 全串、bcrypt `$2a$…`、连续 24+ 位 hex/base64 密钥状串 → `••••`（keyDisplay 掩码形态 `sk-llm-xxxx…1234` 安全可保留）；③ 摘要 JSON 上限（默认 2000 字符）截断并标 `_truncated`。

**Rationale**: 签发响应含 plaintext、渠道/身份源含凭据——这是 SC-002「秘密零出现」的两类已知源；黑名单防新字段、形态防改名；截断防批量长载荷撑表（原文归平台 traceId 互查）。

**Alternatives considered**: 白名单字段法——每动作字段各异维护爆炸 → 拒绝。

## D3 操作者身份：请求线程取 ActorContextHolder，内部路径记系统身份

**Decision**: 切面从 `ActorContextHolder.current()` 取 memberId/username（HTTP 请求线程必有——签名链已保证登录态）；非请求线程触发（启动种子、同步作业）由显式 `AuditSink.record(systemActor, …)` 记 `actor_kind=SYSTEM` + 作业名（FR-015/A2 可区分）。

## D4 认证事件不走切面走显式发射

**Decision**: login/logout/踢线/锁定事件由 `AdminAuthAppService` 等处**显式** `AuditSink.record`（action=login_success/login_fail/lockout_triggered/logout/session_revoked），载荷仅账号/IP/原因/计数——登录方法入参含 password，若走切面序列化有泄露面（黑名单兜得住但不入险门）；且登录成功时 ActorContext 尚未建立。

## D5 存储建模：`gw_admin_audit` 单表 + 三查询索引（V6）

**Decision**: 列：`id`(PK, 兼稳定序)、`created_at(3)`、`actor_member_id NULL`、`actor_name`、`actor_kind MEMBER|SYSTEM`、`action VARCHAR(64)`、`resource_type VARCHAR(32)`、`resource_id VARCHAR(64)`（字符串容纳复合定位）、`summary TEXT`（掩码+截断 JSON）、`result OK|FAIL`、`code VARCHAR(32)`（BIZ-*/gwCode/success 空）、`client_ip`、`trace_id`、`req_id`。索引：`(created_at)`、`(actor_member_id, created_at)`、`(resource_type, resource_id, created_at)`、`(action, created_at)`。无业务更新/删除路径（FR-002 由「无代码」保证，仅清理作业 DELETE 过期）。

**Rationale**: 与旧表同形而上（旧=单 detail 列），拆分 result/code/actor_kind/trace 满足筛选与互查；created_at 精度 3 位 + id 稳定序（SC 列表同刻不跳）。

## D6 覆盖对账：显式「读白名单 + 其余写必标」测试（FR-011）

**Decision**: `AuditCoverageTest`（web 模块）：反射列 `RequestMappingHandlerMapping` 全部管理面 POST/GET 端点；维护**只读端点白名单**（`*/page`、`*/detail`、`*/status`、`/portal/overview`、`/approvals/pending-count`、`/auth/me`、`/apps/{id}/code-samples`…逐条注释理由）；断言：白名单外的全部端点方法 MUST 带 `@Audited`，缺口点名失败。login/logout 特殊豁免（D4 显式通道）。

**Rationale**: 命名启发不可靠（page 也是 POST），显式白名单 = 评审过的清单，退化即红。

## D7 查询与导出：POST /audit/page|detail + GET export.csv（白名单 +1）

**Decision**: `AuditQueryService` + `AuditController`（`@RequireRole{PLATFORM_ADMIN, READ_ONLY}`，团队管理员不可见=D 判定见 spec FR-009）：筛选=时间(默认近7天，跨度上限如 92 天)/actorMemberId/action/resourceType/resourceId/result/keyword(summary LIKE)；分页 size 钳 100、时间倒序 id 次键；`GET /audit/export.csv`（@ParameterObject + downloadFile 通道，白名单+1 登记）。

## D8 保留期清理与配置

**Decision**: `llm-gateway.audit.{enabled:true, retentionDays:180, queueCapacity:2000, batchSize:100, flushIntervalMs:1000, summaryMaxChars:2000}`（GatewayProperties 新 Audit 块，Metering 同构）；`@Scheduled` 每日批删（LIMIT 5000 循环）过期行，ZoneLog 运行日志（删除条数）；enabled=false 整体退位（丢弃计数照记，给离线/排障场景）。

## D9 性能红线与测试基线

**Decision**: SC-004 验证=同路径 p95 对照（管理面冒烟级，非压测红线）；测试：AuditMasker 形态/黑名单双层用例、切面成功/异常双录、Actor 归属、队列满丢弃计数、覆盖对账红/绿、认证事件、清理边界（保留期参数化）、查询筛选矩阵、导出 diff；IT：真实库写删闭环；隔离参数 `zone_llm_gateway_test_b4`/Redis db **13**。e2e 增第 13 段（改配置→查审计命中→敏感零出现）。真实 CH 手跑重算/互查项并入 quickstart（平台容器需拉起，平台侧遗留已登记）。

**Alternatives considered**: 审计入 CH——owner 已拍 MySQL 自有表 → 拒；WAL/MQ 强不丢——超批 4 边界（A2 尽力而为已锁）→ 拒。
