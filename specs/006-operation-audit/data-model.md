# Phase 1 Data Model: 管理操作审计（批 4）

**Feature**: specs/006-operation-audit | **Date**: 2026-12-22 | 依据：research.md D5/D8

## 变更总览

1 张新表（`gw_admin_audit`），零既有表改动。Flyway `V6__operation_audit.sql`。

## 1. `gw_admin_audit`（审计条目，只增）

| 列 | 类型 | 约束/默认 | 语义 |
|---|---|---|---|
| `id` | BIGINT | PK AUTO_INCREMENT | 兼同刻稳定排序次键 |
| `created_at` | DATETIME(3) | NOT NULL DEFAULT CURRENT_TIMESTAMP(3) | 库时间为准（时钟回拨免疫） |
| `actor_member_id` | BIGINT | NULL | 真实操作成员；SYSTEM 行为 NULL |
| `actor_name` | VARCHAR(64) | NOT NULL | 成员名/账号；系统记作业名（如 `system:startup-seed`） |
| `actor_kind` | VARCHAR(8) | NOT NULL DEFAULT 'MEMBER' | `MEMBER` / `SYSTEM` |
| `action` | VARCHAR(64) | NOT NULL | 动作名（沿用 @Audited action 命名域：create_app/update_key_status/login_fail…） |
| `resource_type` | VARCHAR(32) | NOT NULL | app/api_key/channel/model/route/provider/team/member/identity_source/budget/auth… |
| `resource_id` | VARCHAR(64) | NULL | 字符串容纳复合定位（如 `app:2`、`member:7`）；无实体动作可空 |
| `summary` | TEXT | NULL | 掩码+截断 JSON（≤`summaryMaxChars`，默认 2000，超限带 `_truncated:true` 标记） |
| `result` | VARCHAR(4) | NOT NULL | `OK` / `FAIL`（FR-005 失败亦留） |
| `code` | VARCHAR(32) | NULL | 失败码（BIZ-*/数据面码）；成功空 |
| `client_ip` | VARCHAR(64) | NULL | `ZoneIpUtils.getClientIp()`（内部行为空） |
| `trace_id` / `req_id` | VARCHAR(32/26) | NULL | ZoneTraceContext 双标识（与平台 access 行互查锚） |

- 索引：`idx_created(created_at)`、`idx_actor(actor_member_id, created_at)`、`idx_resource(resource_type, resource_id, created_at)`、`idx_action(action, created_at)`
- **不变式**：无应用层 UPDATE/DELETE 路径；唯周期清理 DELETE `created_at < now - retentionDays`（批量 5000 循环，运行日志留痕）

## 2. 配置（`llm-gateway.audit.*`，GatewayProperties 新 Audit 块，Metering 同构）

| 键 | 默认 | 语义 |
|---|---|---|
| `enabled` | true | 关=切面仍计数丢弃、不落库（离线/排障位） |
| `retention-days` | 180 | 保留期（下限如 7，防误设 0 即清空） |
| `queue-capacity` | 2000 | 内存有界队列 |
| `batch-size` / `flush-interval-ms` | 100 / 1000 | 微批 |
| `summary-max-chars` | 2000 | 摘要截断 |

## 3. 派生模型

- **审计行（查询投影）**：列表=除 summary 全文外的要素 + summary 首行摘要；明细=全量
- **丢弃计数**：`AuditSink.droppedCount()` → Monitor 快照新键 `droppedAudits`（同 `meterDropped` 模式，总览可观测）
- **认证事件**：同表承载（resource_type=`auth`，actor_member_id 登录失败可为 NULL+actor_name=入参账号）——单表统一筛选面，不设第二实体

## 4. 掩码规则（写入前，AuditMasker 单点）

1. 字段名黑名单（大小写不敏感子串）：`password, plaintext, secret, token, credential, keyhash, salt, apikey, envkey, cookie, authorization` → 值替 `••••`
2. 值形态：`sk-llm-`+32hex 全串、`$2[aby]$` bcrypt、≥24 位连续 hex/base64 密钥状 → `••••`；`sk-xxxx…yyyy` 掩码形态（≤17 字符展示态）保留
3. 截断：超 `summary-max-chars` 截尾并附 `_truncated:true`

## 5. 校验/边界规则（查询面）

- `AuditPageReq`：from/to 必填缺省（近 7 天），跨度 ≤ 92 天（超出 BIZ-4001）；page/size 同 PageReq（size 钳 100）
- 导出 GET：POJO 绑定同参数；行数上限护栏（如 5 万，超限提示缩范围——防拉全表拖库）
- 权限：`@RequireRole{PLATFORM_ADMIN, READ_ONLY}`；detail/page/export 一致（BIZ-4003 兜底）
