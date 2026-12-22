# Tasks: 用量治理与成本分摊（批 3a）

**Input**: Design documents from `specs/004-usage-governance/`

**Prerequisites**: plan.md, spec.md, research.md（D1–D12）, data-model.md（列约束真源）, contracts/（admin-api.md · data-plane.md）, quickstart.md

**Tests**: INCLUDED——owner 固定期望（全量化测试 + 逐故事 TDD，RED→GREEN 亲见失败）。

**Organization**: 按用户故事分组；每故事独立可测可交付。**路径简写**：`domain/` = `server/zone-llm-gateway-domain/src/main/java/com/zone/llmgateway/domain/`；`infra/` = `server/zone-llm-gateway-infrastructure/src/main/java/com/zone/llmgateway/infrastructure/`；`service/` = `server/zone-llm-gateway-service/src/main/java/com/zone/llmgateway/service/`；`web/` = `server/zone-llm-gateway-web/src/main/java/com/zone/llmgateway/web/`；`bootstrap/` = `server/zone-llm-gateway-bootstrap/`；`ui/` = `web/src/`；测试目录同理映射 `src/test`。

## Phase 1: Setup (Shared Infrastructure)

- [ ] T001 原型定稿 `prototype/pages/usage.html`（v6 令牌，对齐批 2 members/portal 定稿方式）：Stats 五新签（团队/成员/密钥/分摊/预算）+ 预算三态灯 + 分摊表含未归因与合计导出钮 + 密钥限额弹窗（建议值预填态）+ 成员汇总卡；密表宽度纪律自检（scrollWidth==clientWidth）
- [ ] T002 基线登记：`cd server && mvn clean test`（批 2 基线 395）与 `cd web && pnpm test`（127）跑通存档；确认集成隔离参数约定 `zone_llm_gateway_test_b3`/db 11 不与在跑会话冲突（总纲/AGENTS 变更登记于 T041 批次条目）

---

## Phase 2: Foundational (Blocking Prerequisites)

**⚠️ CRITICAL**: 本段完成前不得开始任何用户故事。

- [ ] T003 新建 `bootstrap/src/main/resources/db/migration/V4__usage_governance.sql`：按 data-model.md §1–§3 加列换索引——`gw_usage_stat_day.key_id/owner_member_id` + `DROP INDEX uk_stat_day` + 新 `uk_stat_day(stat_date, app_id, alias, channel_id, key_id)`；`gw_api_key.qpm_limit/concurrency_limit/daily_token_quota`；`gw_app/gw_team.budget_limit/budget_alert_pct/budget_hard_stop`；存量零回填
- [ ] T004 [P] DO/Translator 扩列：`infra/persistence/dataobject/GwUsageStatDayDO.java`、`GwApiKeyDO.java`、`GwAppDO.java`、`GwTeamDO.java` 与对应 `infra/persistence/translator/` 类同步新列（T003 后）
- [ ] T005 [P] `domain/event/UsageRecorded.java` 增 `ownerMemberId`；认证装配链（auth 步密钥实体→PipelineContext→事件组装）快照带入；测试 `service/.../DataPlaneAuthSnapshotTest.java`
- [ ] T006 限流主体对象化：新建 `domain/valueobject/LimitSubject.java`（kind∈{APP,KEY}）；`domain/repository/RateLimitRepository.java` 与 `domain/service/ConcurrencyLimiter.java` 接口收编为 LimitSubject 寻址（应用级 Redis 键面 `lg:qpm:a:` 不变防升级窗口清零，密钥新维度 `k:` 前缀）；`infra/persistence/repository/RateLimitRepositoryImpl.java` 实现 + 单测
- [ ] T007 日账读原语：新建 `domain/repository/UsageStatRepository.java`（月成本按组织范围 SUM、日 tokens 按 key、多维 GROUP BY 分页）+ `infra/persistence/repository/UsageStatRepositoryImpl.java`（MyBatis 原生 SQL，注意批 2 教训：Wrapper 单测需 TableInfo 预热）+ 单测
- [ ] T008 用量短缓存：新建 `infra/budget/BudgetUsageCacheImpl.java`（Redis 60s 键含 target+月份，D3/D4 共用；提供 save 主动失效钩子）+ 单测（伪时钟）
- [ ] T009 错误码定码：`domain/GatewayErrorCode.java` 增 `BUDGET_EXCEEDED(403,"budget_exceeded","permission_error")`；docs/错误码登记.md 登记 BIZ-7008/BIZ-7009（data-model.md §7）

**Checkpoint**: 地基就绪——US1–US5 可并行开工

---

## Phase 3: User Story 1 - 用量归因与四层维度报表 (P1) 🎯 MVP 上半

**Goal**: 每次调用可归因到密钥/成员/项目/团队；Stats 新增团队/成员/密钥签与下钻。
**Independent Test**: 两团队两成员真实调用后四层汇总一致、下钻对账、RBAC 可见、历史行落未归因（quickstart §2）。

- [ ] T010 [P] [US1] RED：`infra/meter/MeterCollectorAttributionTest.java`——成功/失败行写 key_id、owner_member_id 快照、无 key 入 0 桶断言
- [ ] T011 [US1] GREEN：`infra/meter/MeterCollector.java` upsertStat 增维入行（selectOne 键含 key_id；T010 转绿）
- [ ] T012 [P] [US1] RED：`infra/gateway/PlatformAccessQueryImplTest.java`——重算 GROUP BY 增 appKeyId、owner 现值回填、未归因语义
- [ ] T013 [US1] GREEN：`infra/gateway/PlatformAccessQueryImpl.java` 重算 SQL 改造（`JSONExtractInt(attrs,'appKeyId')` 分组；真实 CH 26.8 手跑记录贴台账；函数名用 `toInt64OrNull` 系新 API 教训沿用）
- [ ] T014 [P] [US1] RED：`service/StatsGovernanceTest.java`——byTeam/byMember/byKey 服务契约、PageRes 分页（FR-017 无隐形上限）、角色可见性矩阵（D9，TA/M 越权 BIZ-4003、未归因 M 不出明细）
- [ ] T015 [US1] GREEN：`service/service/StatsService.java(+impl)` 三查询 + `service/response/MemberUsageRowRes.java`、`KeyUsageRowRes.java` + converter；javadoc/@Schema 基线
- [ ] T016 [US1] `web/controller/StatsController.java` 新端点 `POST /stats/by-team|by-member|by-key`（类级 @ZoneSignCheck 继承 + @RequireRole + @Operation/@Schema + impl guard 射程）+ `web/.../StatsControllerRouteTest.java` 装配例
- [ ] T017 [P] [US1] RED：`ui/pages/Stats.test.tsx` 扩展——三新签渲染/下钻点击/分页/成员范围
- [ ] T018 [US1] GREEN：`ui/pages/Stats.tsx` 签化改造（1:1 对齐 T001 原型）+ `ui/api/client.ts` 新调用；tsc/build 零错

**Checkpoint**: US1 独立可演示（归因报表）

---

## Phase 4: User Story 2 - 成本分摊报表与导出 (P1) 🎯 MVP 下半

**Goal**: 分摊表（团队/项目/成员 groupBy）含占比、合计、未归因桶与同口径 CSV。
**Independent Test**: 确定性用量核对逐行金额/占比/合计与 CSV 与页面 diff 零（quickstart §2.2–2.4）。

- [ ] T019 [P] [US2] RED：`service/AllocationContractTest.java`——rows/unattributed/total 结构、SC-002 容差、includeZero 空日显式零、TA 仅本团队行且平台总额不可见
- [ ] T020 [US2] GREEN：`service/service/impl/StatsServiceImpl.java` allocation 视图（基于 T007 原语）+ `AllocationReq/AllocationRowRes/AllocationRes`
- [ ] T021 [US2] `web/controller/StatsController.java` 增 `POST /stats/allocation` + `GET /stats/allocation/export.csv`（`@ParameterObject` POJO 绑定、`ResponseEntity<byte[]>`、GET 白名单登记 docs + OpenApiConfig 分组零改确认）
- [ ] T022 [P] [US2] `ui/pages/Stats.tsx` 分摊签 + `ui/api/client.ts downloadFile` 复用导出；测试断言行集/合计一致

**Checkpoint**: 「这个月谁花了多少钱」有账可查 + 可交财务

---

## Phase 5: User Story 3 - 预算管控（状态灯+可配硬停） (P2)

**Goal**: 团队/项目月度金额预算、三态灯、硬停 403 budget_exceeded、变更分钟级恢复。
**Independent Test**: 小额预算越阈/越支灯流转、默认不拦、硬停拦截与提额恢复、团队/项目两层语义可区分（quickstart §3）。

- [ ] T023 [P] [US3] RED：`domain/BudgetStateTest.java`——App/Team.budgetStateOf 三态边界（79/80/100/101%）、硬停前置（budget_limit 必填）、账期月归零
- [ ] T024 [US3] GREEN：`domain/entity/App.java`、`Team.java` 预算字段（约束引用 data-model.md §3：`gw_app.budget_limit`/`gw_app.budget_alert_pct`/`gw_app.budget_hard_stop` 与 team 同名列）+ 谓词方法；Translator 同步
- [ ] T025 [P] [US3] RED：`service/BudgetAdminServiceTest.java`——page 聚合（月已用+ratio+status）、save @Valid BIZ-7008 各分支、解限哨兵(-1)、保存清缓存钩子、status 汇总（watch/over 计数）
- [ ] T026 [US3] GREEN：新建 `service/service/BudgetAdminService.java(+impl)` + `web/controller/BudgetController.java`（三端点，角色矩阵）+ Req/Res/@Schema/javadoc
- [ ] T027 [US3] `service/service/impl/DataPlanePipelineServiceImpl.java` checkGovernance 追加预算硬停闸（项目→团队层级序、message 点名层级=D5/contracts/data-plane §2；拒绝走 recordFailure 失败行；流式=首帧前真实 403）+ 集成 `bootstrap/.../BudgetHardStopIT.java`（含提额恢复与在途流不掐断）
- [ ] T028 [P] [US3] `ui/pages/Stats.tsx` 预算签 + `ui/pages/Dashboard.tsx` 预算状态条 + `ui/pages/Apps.tsx` 行内预算快捷列；测试含三态灯与硬停开关确认弹层（脏数据/影响提示同 routes 守卫风格）

**Checkpoint**: 财务兜底闸可用（默认关闭=零感知）

---

## Phase 6: User Story 4 - 公平使用：密钥级限额与成员汇总 (P2)

**Goal**: 密钥三限额（严于以更严者拒、不设=零变化）、表单建议值自动带出、成员汇总视图。
**Independent Test**: qpm=5 打 10 拒 5、双槽对称释放、日 token ≤1 分钟开始拒、汇总=逐钥求和（quickstart §4）。

- [ ] T029 [P] [US4] RED：`service/KeyLimitGovernanceTest.java`——密钥闸与应用闸独立判定（US4 场景 7 以更严者拒）、未设限路径零新键零查询（SC-006）、App+Key 双并发槽 acquire/release 对称（含批 0 流中断释放接线）
- [ ] T030 [US4] GREEN：`domain/entity/ApiKey.java` 限额字段（约束引用 data-model.md §2：`gw_api_key.qpm_limit`/`gw_api_key.concurrency_limit`/`gw_api_key.daily_token_quota`，NULL/0=不设）+ 谓词；`service/.../DataPlanePipelineServiceImpl.java` 密钥第二道闸（T006 subjects + T008 日 tokens）
- [ ] T031 [P] [US4] Keys 面限额字段：`service/request/` KeysCreate/Update Req 增三字段（@Valid 范围→BIZ-7009）+ `ApiKeyRes` 补限额与 todayTokens + `web/controller/KeysController 面` 与 `service/.../ApiKeyAdminServiceImpl.java`；契约测试先行 `service/KeyLimitContractTest.java`
- [ ] T032 [P] [US4] 汇总视图：`POST /portal/overview` 补 myUsage/逐钥限额、`POST /members/detail` 补 usageSummary+keys（`service/.../PortalAppServiceImpl.java`、`MemberAdminServiceImpl.java`）+ 测试（本人/管理员边界）
- [ ] T033 [US4] `ui/components/keys/KeysDrawer.tsx` 与 `ui/pages/Portal.tsx`：限额编辑区+建议值派生预填（D6 前端派生：项目值÷在用密钥数，可改可清空）+ 成员汇总卡（Members 详情）+ 各组件测试

**Checkpoint**: 一人多钥总账与细粒度闸可用

---

## Phase 7: User Story 5 - 统计口径修复 (P3)

**Goal**: 渠道分布恒显渠道名；随机别名统计零增殖（`_unknown` 桶，增量与重算同规则）。
**Independent Test**: id 撞车渠道名称正确；1000 随机别名后明细行 +0 且重算覆盖不回退（quickstart §5）。

- [ ] T034 [P] [US5] RED：`service/ChannelNameFixTest.java`——groupStats 渠道维度不触发应用名替换、重名 `name(code)` 回退
- [ ] T035 [US5] GREEN：`service/service/impl/StatsServiceImpl.java` 名称替换按维度分发（D8）+ `GroupRowRes` 补 code 字段
- [ ] T036 [P] [US5] RED：`infra/UnknownAliasBucketTest.java`——model_not_found 行 alias 归一 `_unknown`（计数保留）、访问行原别名不动、重算同规则幂等（T013 覆盖后复跑）
- [ ] T037 [US5] GREEN：`infra/meter/MeterCollector.java` + `infra/gateway/PlatformAccessQueryImpl.java` 归一（同一判定函数收口，防两链漂移）
- [ ] T038 [P] [US5] `ui/pages/Stats.tsx` 渠道图标签源改 + 明细「未知别名（合并）」折叠行展示 + 测试

**Checkpoint**: 账目干净（分摊信任基础）

---

## Phase 8: Polish & Cross-Cutting

- [ ] T039 `scripts/e2e.sh` 增四段：预算硬停 403 budget_exceeded、密钥 QPM 429、随机别名统计零增殖、分摊导出与页面 diff；全链复跑（真实 zhipu）
- [ ] T040 [P] 文档同步：AGENTS.md 批 3a 条目与速览、docs/错误码登记.md 复核、docs/部署指南.md 预算/限额运维节、CHANGELOG.md
- [ ] T041 全量回归：`mvn clean test`（395 基线+新增全绿）+ ArchUnit 七条 + 集成（b3/db11 隔离+禁虚拟线程）+ `pnpm test/tsc/build` + 零违例自查（Controller 无裸 catch/MDC、guard 射程覆盖新 impl、JsonUtil 收口）
- [ ] T042 quickstart.md 全项执行留痕（含 US3 团队/项目两层硬停矩阵）→ 归档 `.superpowers/sdd/2026-12-22-usage-governance/`
- [ ] T043 浏览器全链走查（登录→Stats 新签下钻导出→预算灯与硬停→Portal 限额→Members 汇总→渠道图名称）+ 既有九页回归；SC-006 实证（不设限部署 e2e 十步 diff）

---

## Dependencies & Execution Order

### Phase Dependencies

- Setup（T001–T002）无依赖；**T001 原型先行**是 UI 类任务（T017/018/022/028/033/038）的定稿前提
- Foundational（T003–T009）**阻塞全部故事**：T003→T004/T024/T030；T006/T007/T008→US1/US3/US4 服务端；T009→US3/US4
- 故事间依赖：**US2 依赖 US1**（分摊基于归因维度）；US3、US4 相互独立、仅依赖 Foundational + US1 的归因列；US5 与 US3/US4 独立（T037 与 T011 同文件串行即可）
- 建议顺序：Foundational → US1 → {US2, US3, US4 并行} → US5 → Polish（单人串行等价：按优先级序）

### Parallel Example（Foundational / US1 内）

```bash
# Foundational 并行组：T004、T005、T006、T007 互不同文件
# US1 并行组：T010 | T012 | T014 | T017（测试先行 RED）
```

## Implementation Strategy

- **MVP = Phase1–2 + US1 + US2**：归因+分摊即评审核心产出（「承重墙后的第一本账」），可先行定版演示
- **US3/US4 = 治理闸**：默认关闭交付，开启是运营动作——可分次灰度
- **US5 = 信任修复**：随本批收口，独立小增量
- 每任务后提交；每 Checkpoint 停线独立验证（quickstart 对应节）

## Notes

- 全程遵守 plan.md Constitutional Check 十条（ArchUnit 首跑、GET 白名单仅 +1、实体不出 Controller、guard 射程、@ZoneSignCheck+@RequireRole、javadoc/@Schema 基线、fastjson2/JsonUtil）
- k6 压测对比维持批 1「延后」登记；`@Audited` 惰性、审计存储=批 4；审批流=批 3b
