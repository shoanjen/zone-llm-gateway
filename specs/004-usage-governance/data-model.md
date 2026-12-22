# Phase 1 Data Model: 用量治理与成本分摊（批 3a）

**Feature**: specs/004-usage-governance | **Date**: 2026-12-22 | 依据：[research.md](research.md) D1–D11

## 变更总览

零新表；4 张表加列 + 1 处索引替换（Flyway `V4__usage_governance.sql`）。默认值全部等价「关闭/不设」，存量行语义不变。

## 1. `gw_usage_stat_day`（用量日聚合，扩展归因维度）

| 列 | 类型 | 约束/默认 | 语义 |
|---|---|---|---|
| `key_id` | BIGINT | NOT NULL DEFAULT 0 | 归因密钥；**0=未归因桶**（历史存量、无法追溯行；批 0 后事件恒带 keyId，新行仅认证外路径为 0） |
| `owner_member_id` | BIGINT | NOT NULL DEFAULT 0 | **事件时刻**密钥归属成员快照（FR-014 移交/停用/删除不改历史）；0=未归因 |

- 索引：`DROP INDEX uk_stat_day` → `ADD UNIQUE KEY uk_stat_day(stat_date, app_id, alias, channel_id, key_id)`
- 既有列不动；`alias` 新增保留值 **`_unknown`**（D7：未知模型别名行归一入桶，访问行侧原别名不受影响）
- 查询派生维度（不落列）：团队 = `app_id → gw_app.team_id`（现值 join，D1）；项目=app 本身
- 写入方：`MeterCollector.upsertStat`（增量）与 `PlatformAccessQueryImpl` 夜间重算（含 appKeyId 分组 + 重算窗口内 owner 现值回填 + `_unknown` 归一）——两条链路 MUST 同规则，否则重算覆盖漂移

## 2. `gw_api_key`（密钥，新增公平使用三限额）

| 列 | 类型 | 约束/默认 | 语义 |
|---|---|---|---|
| `qpm_limit` | INT | NULL | 每分钟调用上限；NULL/0=不设限 |
| `concurrency_limit` | INT | NULL | 并发上限；NULL/0=不设限 |
| `daily_token_quota` | BIGINT | NULL | 每日 token 上限；NULL/0=不设限 |

- 校验（@Valid + BIZ-7009）：三值各自 `≥1`（或 null）；仅范围与类型校验——**允许严于或宽于项目级**，判定语义为「两道闸独立、以更严者拒」（D4/D5，US4 场景 7）
- 语义状态：`无限额（默认）→ 项目级行为零变化`；`已设限 → 追加第二道闸`。编辑权限=管理员或归属成员本人（批 2 门户边界）

## 3. `gw_app` / `gw_team`（预算配置，同型三列）

| 列 | 类型 | 约束/默认 | 语义 |
|---|---|---|---|
| `budget_limit` | DECIMAL(12,2) | NULL | 月度金额预算（元）；NULL=未设预算（不参与预算视图） |
| `budget_alert_pct` | INT | NOT NULL DEFAULT 80 | 触阈百分比；校验 `1 ≤ x ≤ 100`（越界 BIZ-7008） |
| `budget_hard_stop` | TINYINT | NOT NULL DEFAULT 0 | 超预算硬停开关；校验：开启时 `budget_limit` 必填非空（否则 BIZ-7008） |

- 账期=自然月（东八区月首 00:00 起，与日聚合 `stat_date` 对齐）；**不存用量**——已用金额=日账 SUM（D3），跨月自动归零
- 团队预算与其下项目预算相互独立，判定链：请求命中密钥 → 项目闸（配额/QPM/并发，既有）→ **密钥闸**（D4）→ **项目预算硬停** → **团队预算硬停**（D5，错误 message 点名层级，US3 场景 5）

## 4. 派生模型（查询期对象，不落库）

- **预算状态（三态灯）**：`NORMAL(已用<阈值%) → WATCH(≥阈值且≤100%) → OVER(>100%)`；`已用=SUM(cost) 本月（组织范围）`；输入=预算列+日账；滞后 ≤1 分钟口径（SC-003 的 5 分钟余量）
- **分摊行**：`对象(团队/项目/成员/密钥) × 期间 × {请求数, 成功数, tokens, 成本, 占比}`；合计行=明细和+未归因桶；明细行排序成本降序；成员维度=按 `owner_member_id` 聚合（含改名快照现值 join）
- **成员用量汇总**：成员 × {密钥明细行[], 合计} + 逐钥限额状态（`已用/上限` 或「不设限」）
- **`LimitSubject(kind, id)`**（domain valueobject）：kind ∈ {APP, KEY}；`RateLimitRepository`/`ConcurrencyLimiter`/Redis 键统一按此寻址（`lg:qpm:a|k:{id}`），应用级旧行为收编为 `LimitSubject.app(id)` 不改键面（避免升级瞬间窗口清空）——键新增 `k:` 前缀维度

## 5. 关系图

```
gw_team 1──n gw_app(项目) 1──n gw_api_key n──1 gw_member(owner_member_id 快照入日账)
   │budget*        │budget*          │qpm/conc/daily_token 限额
   └───────────────┴──── 组织范围 ────┴──────► gw_usage_stat_day(stat_date, app_id, alias, channel_id, key_id, owner_member_id)
```

## 6. 状态迁移与不变式

- 预算：设限↔解限任意切换；解限=从预算视图移除（历史日账不动）。硬停开启态下数据面拒绝**新**请求；已建立流不掐断（spec edge case，与配额同语义）
- 密钥：限额三列可独立设/清；移交（owner 变更）不改日账历史快照列（新行用新 owner，自移交时刻起）
- 停用/删除密钥：数据面拒绝照常；报表历史行保留（key_id 悬挂无妨，join 用 LEFT + 「已删除密钥#id」标签回退——FR-014 快照语义）
- 未归因桶收敛不变式：V4 上线后任何新成功/失败调用（认证后）MUST 使 `key_id>0`；「未归因」只减不增（SC-002 核对项）

## 7. 错误码登记（新增）

| 码 | 段 | 语义 | 出处 |
|---|---|---|---|
| `budget_exceeded` | 数据面 gwCode（403, permission_error） | 项目/团队预算硬停命中 | D5 |
| BIZ-7008 `BUDGET_INVALID` | 管理面 | 预算参数非法（金额越界/阈值越界/硬停未设预算即开） | D5 |
| BIZ-7009 `KEY_LIMIT_INVALID` | 管理面 | 密钥限额字段非法 | D5 |

（限额拒绝数据面复用 `rate_limit_exceeded` 429 / `quota_exceeded` 403，message 点名 key scope——不占新码，保持 OpenAI 兼容错误集收敛）
