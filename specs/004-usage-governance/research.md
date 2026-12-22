# Phase 0 Research: 用量治理与成本分摊（批 3a）

**Feature**: specs/004-usage-governance | **Date**: 2026-12-22

代码事实基线（本轮实地核对）：`UsageRecorded` 事件已带 `apiKeyId` 但 `gw_usage_stat_day` 无该维度（`uk_stat_day(stat_date, app_id, alias, channel_id)`）；CH 访问行 attrs 已含 `appKeyId`（`StructuredLogEmitter.emitAccess`，夜间重算 `PlatformAccessQueryImpl` 现 `GROUP BY appId, alias, channelId`）；治理链 `DataPlanePipelineServiceImpl.checkGovernance` 依序应用级 QPM→并发→日月 token 配额；通知链路已于 2026-12-06 整体退役；Flyway 现至 V3；错误码 BIZ-7xxx 已用至 7007。

## D1 用量归因的落地方式：聚合表扩维（而非新表/CH 查询）

**Decision**: `gw_usage_stat_day` 增列 `key_id`、`owner_member_id`（BIGINT NOT NULL DEFAULT 0，0=未归因桶），唯一键换为 `uk_stat_day(stat_date, app_id, alias, channel_id, key_id)`；`UsageRecorded` 增 `ownerMemberId`（认证步从密钥实体快照带入）；夜间重算加 `appKeyId` 抽取分组并以 `gw_api_key.owner_member_id` 现值回填成员列。团队维度**不落列**，查询期经 `app_id → gw_app.team_id` join 现值派生。

**Rationale**: 归属链的原料已在（事件带 keyId、CH attrs 带 appKeyId），最小改动是补聚合粒度而非另建账本；MySQL 聚合表是管理报表唯一真源（edge case：报表主链路不依赖日志平台可用）；成员列快照满足 FR-014（移交/停用不改历史）；团队=项目现归属的语义与 US1 场景 2「计入密钥所在项目的那个团队」一致，且项目改归属后历史分摊跟随团队（「谁现在负责」视角，登记为契约语义）。夜间重算自 V4 上线起自动把近 3 天（重算窗口）数据自愈到新维度；更早历史行 key_id=0 落未归因桶——正好承接 spec「历史不可追溯」假设。

**Alternatives considered**:
- 独立 `gw_usage_stat_key_day` 密钥粒度新表 → 两张日账漂移与双写一致负担 → 拒绝
- 报表直查 ClickHouse common_log → 全新安装平台是可选件，破坏「平台不可达报表照常」的边界；迁移/离线部署双维护 → 拒绝
- 团队也快照落列 → 项目转移团队后历史账目永久留在旧团队，与分摊「当前组织负责」直觉相悖，且组织数据本就可变（批 2 允许调整归属）→ 拒绝

## D2 报表查询链：动作式 POST 新端点 + 全量维度复用同一读模型

**Decision**: `StatsService` 新增 byTeam/byMember/byKey 三查询与 costRows/allocation 分摊视图（含未归因桶与合计行）；`StatsController` 新端点 `POST /stats/by-team|by-member|by-key|allocation`，请求体沿用/扩展 `RangeReq`（分页参数按 FR-017 用 `PageReq` 系）。CSV 导出扩 `/stats/allocation/export.csv`（GET 白名单同款 `@ParameterObject` POJO 绑定 + `ResponseEntity<byte[]>`）。

**Rationale**: 管理面契约基线=动作式 POST + ZoneResult/BIZ 码 + `@ZoneSignCheck` 类级继承 + `@RequireRole`（批 2 已铺）；GET 白名单纪律不破（仅 CSV 导出按既有白名单形态）；Res 化出参、实体不出 Controller（模板结构批次裁决）。

**Alternatives considered**: 给现有 by-app 加 dimension 参数复用单端点 → 语义混杂、@Operation/审计可读性差 → 拒绝。

## D3 预算的用量来源：日账实读 + 短缓存（不新增实时计数器）

**Decision**: 预算本月已用金额＝`SUM(cost) FROM gw_usage_stat_day WHERE 组织范围 AND stat_date ≥ 月初`，经 Redis 60s 缓存（键含目标类型+id+月份，metering flush 无需感知预算）；数据面硬停闸与管理台状态灯读同一 primitives。超预算判定滞后≤1 分钟（微批 flush + 60s 缓存叠加），满足 SC-003。

**Rationale**: 单一真源（日账即成本账，与分摊报表逐行同口径，杜绝「告警数字≠报表数字」）；预算语义是**软闸**（默认只亮灯、硬停可配），分钟级滞后完全可接受，不需要 token 配额那种请求内强判定精度；改动面最小（零新表、零新计数器、零 checkpoint 扩展）。

**Alternatives considered**:
- 仿 `QuotaUsageRepository` 建 Redis 实时金额计数器+checkpoint → 双记账漂移、Redis 丢数恢复、成本 BigDecimal 定点化（×10000 存 long）三笔维护债，为软闸不值 → 拒绝
- 每请求直查 MySQL SUM → 热路径 DB 扫描，高 QPS 放大 → 拒绝（缓存层解决的就是这个）

## D4 密钥级三限额：属性列 + QPM/并发走 Redis 窗口、日 token 走日账

**Decision**: `gw_api_key` 增 `qpm_limit`、`concurrency_limit`、`daily_token_quota`（均 NULL=不设限）。分钟/并发限额在 `checkGovernance` 追加**密钥级第二道闸**（以更严者拒、两闸独立判定，US4 场景 7）：`RateLimitRepository`/`ConcurrencyLimiter` 接口入参对象化 `LimitSubject(kind, id)`（record，domain 纯净；Redis 键 `lg:qpm:k:{keyId}`、并发槽 `active:{k:keyId}`，Lua 窗口逻辑不变）；`PipelineContext` 携带 keyId（已有），释放路径 App+Key 双槽对称归还（复用批 0 流中断归还并发槽的 doFinally 接线）。密钥日 token＝D3 同一 primitives（日账按 key_id 求和 + 60s 缓存），滞后口径 ≤1 分钟并在文档明示（SC-004 的「每日 token ≤1 分钟开始拒」由此成立）。

**Rationale**: 零新表；密钥限额是密钥自身属性（三列与既有 expireAt/status 同类）；日 token 复用 D3 的「日账+缓存」避免给密钥维度再造一套 checkpoint——`gw_usage_stat_day` 已有 key_id（D1）；QPM/并发必须即时精确，沿用 Redis 原子窗口。入参对象化守规范审计条款（新仓储方法用单对象而非散参）。

**Alternatives considered**:
- 独立 `gw_key_limit` 表 → 三列属性建表过度（YAGNI）→ 拒绝
- 密钥日 token 走 Redis 计数器+checkpoint（仿应用级）→ 双真源漂移、迁移面大 → 拒绝
- 成员级强制总闸 → owner 已拍板不做（成员=汇总视图）→ 拒绝

## D5 数据面错误语义：新增 `budget_exceeded`，限额复用 rate 系

**Decision**: `GatewayErrorCode` 新增 `BUDGET_EXCEEDED(403, "budget_exceeded", "permission_error")`；密钥级 QPM/并发超限复用 `RATE_LIMITED(429,"rate_limit_exceeded","rate_limit_error")`，message 点名 scope（如 `key "ci-bot" qpm=10`）；密钥级日 token 复用 `QUOTA_EXCEEDED(403)` message 点名 key。失败访问行沿用 `recordFailure` 链（apiKeyId/alias 已带）；统计入行遵守 D7 保留桶规则。管理面新增错误码登记：BIZ-7008 `BUDGET_INVALID`（预算参数非法：金额/阈值越界、硬停开启但预算未设等）、BIZ-7009 `KEY_LIMIT_INVALID`（限额字段非法/超项目上限约束时——注意本项目密钥限额**允许严于**项目值，不设宽于项目的强制，仅 @Valid 范围校验）。

**Rationale**: OpenAI 兼容错误集内 permission_error/rate_limit_error 是最贴语义的既有类型，SDK 重试分类不被破坏（批 0 状态码工程的延续）；预算是治理拒绝非限流，独立码保证 SC-004「程序化区分」；错误码登记文档要求 BIZ/数据面 gwCode 两处同步（docs/错误码登记.md 流程）。

**Alternatives considered**: 预算也复用 quota_exceeded → 运维排障与调用方策略（退避 vs 找管理员提预算）不可分 → 拒绝。

## D6 签发表单限额建议值：前端派生，零新端点

**Decision**: KeysDrawer 与 Portal 签发表单的限额建议默认值由前端从已加载的项目数据推导：建议 QPM = max(1, 项目 QPM ÷ 项目在用密钥数)、建议日 token = 项目月配额 ÷ 30 ÷ 密钥数（无对应项目值时留空），表单预填、可改可清空（清空=不设限，FR-012）。

**Rationale**: 抽屉/门户场景应用与密钥列表本就在前端（模型工作台/门户批 2 已取全量），纯派生避免新增 GET 端点破坏白名单纪律；符合「功能友好性」长期偏好（自动带出、不让人从零填）。

**Alternatives considered**: 后端 `POST /keys/limit-suggestion` 计算 → 为一次除法建端点+Req/Res+测试面 → 拒绝。

## D7 随机别名统计行：`model_not_found` 行归一保留桶 `_unknown`

**Decision**: 计量入统计时，`gwCode=model_not_found`（或渠道=0 且别名未命中该应用可解析模型集）的行 `alias` 归一为保留桶 `_unknown` 后 upsert；**访问行（CH）保留原别名**（平台可查、trace 归因不受损）。夜间重算 SQL 同规则归一（否则重算覆盖把桶打回原形——实弹必测项）。统计明细接口将 `_unknown` 行以「未知别名（合并）」标签呈现，可单独展开看总量不逐行膨胀。

**Rationale**: SC-005 要求 1,000 次随机别名调用后统计明细零增长；保留计数（FR-016 允许「归入保留桶」），失败率与统计完整性不破；访问行侧不动保住平台侧审计粒度。批 0 遗留观察「失败行按调用方请求的模型别名入统计」由此收口。

**Alternatives considered**: 完全不入统计 → 模型探测类滥用从统计消失，攻击面不可见 → 拒绝；按别名前缀哈希折叠 → 不可读、无法人工确认 → 拒绝。

## D8 渠道名错换修复：名称替换按维度限定

**Decision**: `StatsServiceImpl` 的名称替换逻辑按分组维度分发：仅 app 维度做应用名替换；channel 维度取 `gw_channel.name`（重名回退 `name(code)`），杜绝「渠道 1 显示 Playground 调试台」。前端渠道分布图轴标签同步改用新字段（契约里 GroupRowRes.name 语义按维度文档化）。

**Rationale**: 缺陷根因就是批 0 登记的「groupStats 名称替换对渠道维度同样生效」——修复点在替换处而非展示处；输出渠道名（owner 早期建议渠道编码备选，取名字更友好、编码作回退后缀）。

**Alternatives considered**: 输出渠道编码为主 → 图表可读性差 → 拒绝（编码仅在重名时出现）。

## D9 预算/限额的归属与可见性（RBAC）

**Decision**: 预算配置=平台管理员与团队管理员（团队层仅本团队、项目层限本团队项目，`@RequireRole` + ActorContext.inScope 双守）；密钥限额编辑=管理员或密钥归属成员本人（复用批 2 门户自管边界）；新报表端点按角色过滤范围（平台管理员全量；团队管理员/成员限本团队/本人），「未归因」桶仅平台管理员可见全量明细（防成员借他人未归因行推断总量？——成员视图未归因只并入合计不出明细，登记为契约）。

**Rationale**: 与批 2 角色矩阵一致，不新增角色；未归因桶含组织外历史数据，按最小暴露处理。

**Alternatives considered**: 未归因全员可见 → 团队视图总额与明细不符引起误读 → 拒绝；完全隐藏 → SC-002「合计含未归因显式在列」需可见行 → 折中为管理员可见明细、其他角色并入合计不出行。

## D10 前端落位与原型先行

**Decision**: Stats 页签化：趋势/项目/渠道/模型 现有 + 新增 团队/成员/密钥/成本分摊/预算 五签（分摊含导出，预算含状态灯与硬停开关）；总览页加预算异常状态条（触阈/超支计数，US3 场景 1「两屏内」）；成员汇总视图落 Portal（本人卡）与 Members 详情（管理员看任意成员）；Apps 列表行内「预算」快捷列。原型：`prototype/pages/usage.html`（v6 令牌，参照批 2 members/portal 定稿方式）先行定稿再 1:1 还原（owner 固定工作流）。

**Rationale**: 与既有 9+5 页控制台同构；预算与报表强耦合（状态灯就在分摊旁）拆新顶级页反而跳页；v6 令牌+密表宽度纪律沿用渠道表格化批次的实弹经验。

**Alternatives considered**: 独立「治理」页 → 与 Stats 数据双入口漂移 → 拒绝。

## D11 迁移与兼容（V4）

**Decision**: `V4__usage_governance.sql`：① `gw_usage_stat_day` 加 `key_id`/`owner_member_id` + `DROP INDEX uk_stat_day` + `ADD UNIQUE KEY uk_stat_day(stat_date, app_id, alias, channel_id, key_id)`；② `gw_api_key` 加三限额列；③ `gw_app`/`gw_team` 各加 `budget_limit DECIMAL(12,2) NULL`、`budget_alert_pct INT NOT NULL DEFAULT 80`、`budget_hard_stop TINYINT NOT NULL DEFAULT 0`。存量零回填（历史=key_id 0=未归因，天然正确）；默认全关（不设预算/不设限额），存量部署行为零变化（SC-006 回归基准=e2e 十步原样通过）。

**Rationale**: Flyway 纳管基线（batch1 教训：V2 改注释致 checksum 事故的规避=新列只进 V4 不动 V1-V3）；nullable 列与默认关闭保证渐进增强；索引调整在 dev 库体量秒级完成。

**Alternatives considered**: 预算独立表按账期存行 → 需要历史预算版本化？批 3a 非目标（审批流/账期归档=3b+），列化最简 → 拒绝建表。

## D12 测试与验证基线

**Decision**: 后端单测/集成基线=批 2 全量回归 + 新增：MeterCollector 归因与保留桶、PlatformAccessQueryImpl 重算 SQL 新维度（真实 CH 26.8 手跑）、checkGovernance 密钥级双闸与预算硬停（缓存伪时钟）、BudgetStatus 三态派生、限额 @Valid、报表端点 RBAC 矩阵、Translator/DO 列。集成测试隔离参数按批次惯例 `zone_llm_gateway_test_b3` / Redis db **11**（b0=9、b1=10 之后）。e2e.sh 增步骤：预算硬停 403、密钥 QPM 429、随机别名统计零增殖、分摊导出与页面口径 diff。压测对比延后（k6 管理面段仍过期，批 1 已标注）。

**Rationale**: 沿用各批实弹纪律（批 0 泄漏修复、批 1 隔离参数、CH 函数名 `toInt64OrNull` 教训=重算 SQL 必在真实 CH 跑）。

**Alternatives considered**: 随机别名防滥用加请求级速率闸 → 批 0 失败行限流已有，统计侧归桶即达 SC-005 → 不重复造闸。
