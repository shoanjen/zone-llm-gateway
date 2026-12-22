# Phase 0 Research: 准入与提额审批流（批 3b）

**Feature**: specs/005-approval-workflow | **Date**: 2026-12-22

代码事实基线（本轮实地核对）：门户/管理面签发即时（`issueKey` 无门槛，批 2 裁决）；`App` 已有 `qpmLimit/concurrencyLimit/dailyTokenQuota/monthlyTokenQuota/budgetLimit/budgetHardStop`；RBAC=`@RequireRole`+`ActorContext.inScope`；批 3a 治理链闸序 应用→密钥→配额→预算；密钥明文安全模型=签发瞬时返回不落库（`ApiKeyManager` 哈希存储）；Flyway 现至 V4；e2e 现十一段。

## D1 申请单建模：一张 `gw_approval_request` 表 + JSON 载荷，而非按类型分表

**Decision**: 新表 `gw_approval_request`：`type`（KEY_ISSUE/QUOTA_INCREASE）× `app_id` × `applicant_member_id` × `status`（PENDING/APPROVED/REJECTED/CANCELLED/EXPIRED）× `payload`（JSON，接入=签发参数快照；提额=field/currentValue/desired/reason）× `pending_flag`（在途=1、终态=NULL）× 审批人/时间/驳回理由 × `claimed`（接入领取标记）× `claim_expire_at`。唯一键 `uk_pending(app_id, type, applicant_member_id, pending_flag)` 防在途重复。

**Rationale**: 两类申请共享全部状态机/权限/徽标/列表逻辑，差异只在载荷与生效动作——单表+载荷把状态机写一遍；`pending_flag` 技巧用 MySQL 普通唯一索引表达「部分唯一」（NULL 不参与唯一冲突），无生成列/触发器；载荷入 JSON 走 fastjson2/JsonUtil 收口。

**Alternatives considered**: 每类型一表 → 状态机/审批台/分页代码×2、跨类型统一待批列表反而要 UNION → 拒绝；通用工作流引擎（多级/会签/委派）→ 003 已裁决 YAGNI，A2 单级足够 → 拒绝。

## D2 接入申请「批准后领明文」：领取即签发（批准不预发钥）

**Decision**: 批准动作只把申请转 APPROVED 并写 `claim_expire_at`（7 天领取窗口）；申请人在门户/我的申请点「领取」→ 服务端此刻执行既有签发（`issueKey` 内核，归属=申请人），一次性返回明文，申请置 `claimed=1`；领取后不可重复。7 天未领取 → 定时判定转 EXPIRED，申请人可重新发起申请。

**Rationale**: 明文瞬时返回的安全模型（批 2 既定）零破坏——全程没有任何时刻把明文落库/加密暂存；领取动作天然校验「申请人仍有效且仍属团队」（US1 场景 1 领取时刻语义，FR-008 强化）；项目/门槛在批准→领取间被删也只在领取时兜底报错（比预发密钥再回收简单得多）。

**Alternatives considered**: 批准即签发+AES-GCM 暂存明文供后领 → 明文（哪怕密文）落库违反「一次性瞬时」既定模型、需再管密文生命周期 → 拒绝；批准时同步返回给审批人转发 → 明文经手他人，归属与责任混乱 → 拒绝。

## D3 并发批准幂等：状态 CAS 领取式转移

**Decision**: 所有状态转移用 `UPDATE ... SET status=?,... WHERE id=? AND status='PENDING'` 原子 CAS；受影响行=1 才执行生效动作（提额改字段）/进入待领取（接入）；=0 直接返回「已处理」（读终态回显）。提额生效与状态转移同事务（TransactionTemplate 编程式，守模板规范）。

**Rationale**: SC-004 的精确机制；审批台双人同屏是真实场景；MySQL 单语句原子性最简单，无版本号列。

**Alternatives considered**: 乐观锁 version 列重试 → 对「只允许恰好一次生效」语义而言 CAS 更直接 → 拒绝。

## D4 门槛列建模：项目两列 + 本批不做团队默认

**Decision**: `gw_app` 增 `approval_key_issue TINYINT NOT NULL DEFAULT 0`、`approval_quota_increase TINYINT NOT NULL DEFAULT 0`；配置端点 `POST /apps/approval-policy`（动作式，null=保持）。spec 中「团队默认」标为**本批裁剪**（US3 场景 3 的继承规则延后实现，接口预留 null 语义）。

**Rationale**: 默认 0＝A1「存量零感知」红线（SC-002）的结构保证；两列各自独立开关匹配两类申请的独立管控诉求；团队级默认在真实使用中被需求验证前不做（YAGNI，003 同类裁决先例），裁剪不破坏任何验收场景（1/2/4 全在项目级）。

**Alternatives considered**: 单列 `approval_required` 一闸管两类 → 无法分别控（接入严、提额松是常见组合）→ 拒绝；独立配置表 → 两布尔列建表过度 → 拒绝。

## D5 签发/提额入口分流：响应模式字段区分，既有端点不拆

**Decision**: `POST /portal/keys/issue`（及 Apps 侧签发）响应增判别字段：`{mode:"ISSUED", ...KeyIssuedRes}` 或 `{mode:"REQUEST", requestId, message}`——门槛开时创建申请（签发参数存入载荷）不执行签发；提额提交为新端点 `POST /approvals/quota-submit {appId, field: MONTHLY_QUOTA|DAILY_QUOTA|BUDGET, desiredValue, reason}`。前端按 mode 分岔提示（门户/KeysDrawer）。

**Rationale**: 不新增「申请签发」与「即时签发」两套端点（契约分叉维护痛）；既有调用路径（含 e2e/批 2 测试）响应体仅**增**字段，兼容不破坏；提额走独立提交端点而非拦截 /apps/update——直接编辑仍是管理员日常路径，申请只承载「自助提额诉求」。

**Alternatives considered**: 新端点 `/portal/keys/request` 与 issue 并存 → 前端要自己判断门槛态选择端点（状态在服务器），必分叉 → 拒绝；/apps/update 也走审批 → 管理员日常编辑全被挂起，范围爆炸（Q1 基线=只管自助路径）→ 拒绝。

## D6 审批范围与徽标计数

**Decision**: 待批列表/批准/驳回范围= `ActorContext`：平台管理员/只读全量（RO 只读）、团队管理员限 `managedTeamIds`、普通成员仅本人申请（独立「我的申请」视图=门户扩展）；徽标 `POST /approvals/pending-count` 返回当前用户管辖范围待批数，Shell 顶栏 30s 轮询（复用既有轮询习惯，不外发）。

**Rationale**: 与批 2 角色矩阵/批 3a 报表范围同构（无新概念）；RO=财务/审计角色天然该看见待批台账（只读）。

## D7 数据面零变化与审计衔接

**Decision**: 本批**不触数据面**（/v1 协议零变化，签发是管理面动作）；所有新写端点挂 `@Audited`（action=approve_request/reject_request/submit_request/cancel_request/claim_request/approval_policy/quota_submit）+ `@Operation/@Schema` 全量——注解当前惰性，批 4 落地切面后自动纳管（FR-014 铺路）。

## D8 迁移与兼容（V5）

**Decision**: `V5__approval_workflow.sql`：建 `gw_approval_request`（含 uk_pending、idx_app_status、idx_applicant）+ `gw_app` 两门槛列（默认 0）。存量零影响；`KeyIssuedRes` 消费方（前端/e2e/测试）响应加 mode 判别向后兼容验证列入验收。IT 九文件 schema 清单同步加 V5（批 3a 教训直接执行）。

## D9 测试与验证基线

**Decision**: 后端新增单测：状态机全转移+CAS 幂等（并发双批）、领取即签发、门槛分流、越权矩阵、在途去重、载荷校验（提额>现值/字段白名单/金额边界）；集成：接入闭环（申请→批→领→/v1 可用）、提额闭环（申请→批→治理读值变化）、领取过期 EXPIRED、申请人失效拦截；e2e 增第 12 段两闭环用例；前端 vitest：mode 分岔、审批台筛选/批准/驳回、徽标、领取页一次性展示。隔离参数 `zone_llm_gateway_test_b3b` / Redis db **12**。

**Alternatives considered**: 复用 b3 库/db11 → 与批 3a 并行/复跑互踩 → 拒绝（隔离参数机制即为此设）。
