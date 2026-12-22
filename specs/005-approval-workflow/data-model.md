# Phase 1 Data Model: 准入与提额审批流（批 3b）

**Feature**: specs/005-approval-workflow | **Date**: 2026-12-22 | 依据：research.md D1–D8

## 变更总览

1 张新表（`gw_approval_request`）+ `gw_app` 两布尔门槛列。存量零影响（门槛默认 0）。

## 1. `gw_approval_request`（申请单，新表）

| 列 | 类型 | 约束/默认 | 语义 |
|---|---|---|---|
| `id` | BIGINT | PK AUTO | |
| `type` | VARCHAR(24) | NOT NULL | 申请类型：`KEY_ISSUE`（接入）/ `QUOTA_INCREASE`（提额） |
| `app_id` | BIGINT | NOT NULL | 目标项目（应用） |
| `team_id` | BIGINT | NOT NULL | 冗余项目所属团队（审批范围过滤，随申请时快照；项目改归属不追改在途申请） |
| `applicant_member_id` | BIGINT | NOT NULL | 申请成员 |
| `status` | VARCHAR(16) | NOT NULL DEFAULT 'PENDING' | `PENDING/APPROVED/REJECTED/CANCELLED/EXPIRED` |
| `payload` | JSON | NOT NULL | 接入=`{name,owner?,routeId?,expireAt?,qpmLimit?,concurrencyLimit?,dailyTokenQuota?}`；提额=`{field, currentValue, desiredValue, reason}` |
| `field` | VARCHAR(24) | NULL | 提额目标字段冗余列（`MONTHLY_QUOTA/DAILY_QUOTA/BUDGET`）供去重/排序；接入为 NULL |
| `pending_flag` | TINYINT | NULL | 在途=1，终态置 NULL（MySQL 唯一索引 NULL 不冲突→「部分唯一」） |
| `approver_member_id` | BIGINT | NULL | 审批成员 |
| `decided_at` | DATETIME | NULL | 通过/驳回时刻 |
| `reject_reason` | VARCHAR(256) | NULL | 驳回理由（驳回必填） |
| `claim_expire_at` | DATETIME | NULL | 接入批准后领取窗口（默认 +7 天）；过期由定时判定转 EXPIRED |
| `claimed` | TINYINT | NOT NULL DEFAULT 0 | 接入明文是否已被申请人领取 |
| `created_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP | |

- 唯一键 `uk_pending (app_id, type, applicant_member_id, pending_flag)` — 同一申请人对同一项目同一类型只允许一条在途（D1，FR-013）
- 索引 `idx_scope (team_id, status, type)`（审批台范围筛选）、`idx_applicant (applicant_member_id, status)`（我的申请）
- 状态机谓词（实体）：`isTerminal()`（非 PENDING）；生效动作只在「PENDING→APPROVED」首次成功 CAS 时执行一次

## 2. `gw_app`（项目，增门槛两列）

| 列 | 类型 | 约束/默认 | 语义 |
|---|---|---|---|
| `approval_key_issue` | TINYINT | NOT NULL DEFAULT 0 | 该项目新密钥签发是否需审批（1=转申请，0=即时） |
| `approval_quota_increase` | TINYINT | NOT NULL DEFAULT 0 | 该项目配额/预算上调是否需审批 |

- 默认 0＝存量项目行为逐字节不变（SC-002）；变更走 `setApprovalPolicy`（显式覆盖两列）
- 「团队默认」本批**不建列**（D4 裁剪，接口预留 null 语义；后续批补）

## 3. 关系

```
gw_member(applicant) 1──n gw_approval_request n──1 gw_app ──n gw_team
   接入批准&领取 ──▶ 触发现有 issueKey 内核 ──▶ 新 gw_api_key(归属=applicant)
   提额批准     ──▶ 现有 AppRepository.update ──▶ gw_app 配额/预算字段 = desiredValue
   gw_app.approval_* = 门槛闸门（决定即时 vs 建申请）
```

## 4. 载荷 `payload` JSON 形状（JsonUtil 收口，Translator 单点读写）

- **KEY_ISSUE**：`{"name":"ci-bot","routeId":null,"expireAt":null,"qpmLimit":10,"concurrencyLimit":2,"dailyTokenQuota":500000}`（与 `KeyIssueReq` 对齐，批准领取时映射）
- **QUOTA_INCREASE**：`{"field":"MONTHLY_QUOTA","currentValue":1000000,"desiredValue":3000000,"reason":"接入新业务线"}`；`BUDGET` 时值为金额

## 5. 状态机与不变式

```
          ┌──────────── 申请人撤回 ──────────┐
          │                                  ▼
  [提交] → PENDING ──审批人批准──▶ APPROVED ──(接入领取)──▶ APPROVED·claimed=1
          │        └──审批人驳回──▶ REJECTED                └(提额) 已生效终态
          │
          └──(接入批准后未领取且超 claim 窗口)──▶ EXPIRED
```

- **终态**（REJECTED/CANCELLED/EXPIRED/APPROVED）`pending_flag=NULL`，退出唯一在途约束
- **幂等**：批准/驳回仅 `PENDING→目标` 的 CAS 成功者执行生效动作；后到者读终态返回（D3，SC-004）
- **领取唯一**：`APPROVED AND type=KEY_ISSUE AND claimed=0` 才可领取，领取内 CAS 置 claimed=1；已领取返回仅掩码
- **申请人有效性**：领取/批准时校验申请人仍启用且仍属 `app` 团队，否则拒绝（FR-008/edge）
- **提额方向**：`desiredValue > currentValue` 方可提交（本批仅上调，A3）；字段白名单三值

## 6. 校验规则（`@Valid` 字段级 → BIZ-4001；业务态 → BIZ-7010/4003/4004）

| 场景 | 码 | 落点 |
|---|---|---|
| 提额目标值 ≤ 现值 / 非法（≤0/超上限）/ field 非白名单 | BIZ-4001 | `QuotaSubmitReq` 校验 + 服务兜底 |
| 接入申请参数越界（名称/限额，复用批 3a KeyIssueReq 校验） | BIZ-4001 | 提交即校（早失败，不留到批准） |
| 审批/撤回/领取非 PENDING（或已 claimed）态 | BIZ-7010（新增 `APPROVAL_STATE_INVALID`） | `ApprovalServiceImpl` CAS 前/后判定 |
| 申请/项目/申请人不存在或失效 | BIZ-4004 | 服务边界 |
| 非本团队管理员/无权者处理 | BIZ-4003 | `@RequireRole` + `ActorContext.inScope` |

（BIZ-7010 需登记 docs/错误码登记.md；沿用批 3a 已用至 7009）
