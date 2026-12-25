# Tasks: 准入与提额审批流（批 3b）

**Input**: Design documents from `specs/005-approval-workflow/`

**Prerequisites**: plan.md, spec.md（4 故事 P1×2/P2×2）, research.md（D1–D9）, data-model.md（约束真源）, contracts/（admin-api.md · portal-api.md）, quickstart.md

**Tests**: INCLUDED——owner 固定期望（全量化 + 逐故事 TDD RED→GREEN）。

**Path 简写**：`domain/`=`server/zone-llm-gateway-domain/.../domain/`；`infra/`=`server/zone-llm-gateway-infrastructure/.../infrastructure/`；`service/`=`server/zone-llm-gateway-service/.../service/`；`web/`=`server/zone-llm-gateway-web/.../web/`；`boot/`=`server/zone-llm-gateway-bootstrap/`；`ui/`=`web/src/`。

## Phase 1: Setup（共享）

- [x] T001 原型定稿 `prototype/pages/approvals.html`（v6 令牌，对齐 members/usage.html）：审批台双 Tab（待批/已处理）+ 类型/项目/状态筛选 + 批准/驳回弹层（理由必填）+ 载荷现值→申请值对比展示 + 我的申请状态流转 + 顶栏待批徽标态；密表宽度纪律自检（scrollWidth==clientWidth）
- [x] T002 基线登记：`cd server && mvn clean test -Dgw.it.db-name=zone_llm_gateway_test_b3b -Dgw.it.redis-db=12`（批 3a 基线 470 全绿，含既有门户/e2e 签发即时用例为回归红线）与 `cd web && pnpm test`（136）跑通存档

---

## Phase 2: Foundational（阻塞前置，先于所有故事）

**⚠️ CRITICAL**：本段完成前不得开始用户故事。

- [x] T003 新建 `boot/src/main/resources/db/migration/V5__approval_workflow.sql`：建 `gw_approval_request`（列/索引按 data-model.md §1：`uk_pending(app_id,type,applicant_member_id,pending_flag)`、`idx_scope`、`idx_applicant`）+ `gw_app` 增 `approval_key_issue`/`approval_quota_increase`（DEFAULT 0，§2）；存量零回填
- [x] T004 [P] 枚举与实体：`domain/valueobject/ApprovalType.java`（KEY_ISSUE/QUOTA_INCREASE）、`ApprovalStatus.java`（PENDING/APPROVED/REJECTED/CANCELLED/EXPIRED + `isTerminal()`）；`domain/entity/ApprovalRequest.java`（@Data，字段对 §1，`payload` 存 Map/JsonNode 由 translator 收敛，状态谓词 `canApprove/canClaim/canCancel`）
- [x] T005 [P] DO/Mapper/Translator：`infra/persistence/dataobject/GwApprovalRequestDO.java`（@TableName，字段对 §1）、`mapper/GwApprovalRequestMapper.java`（BaseMapper + `casTransition` @Update `UPDATE..SET status=?,approver_member_id=?,decided_at=?,reject_reason=?,claim_expire_at=?,pending_flag=NULL WHERE id=? AND status='PENDING'` 返 int）、`translator/GwApprovalRequestTranslator.java`（载荷读写经 `JsonUtil`，DO 字段名 [[:<:]] 词边界守规则 7）
- [x] T006 `domain/repository/ApprovalRequestRepository.java`（接口）+ `infra/.../repository/ApprovalRequestRepositoryImpl.java`：`save / findById / existsPending(appId,type,applicant) / casTransition(id,toApprover/toStatus,..)→boolean / pageByScope(teamIds?,type?,status?,page,size) / pageByApplicant(memberId,page,size) / setClaimed(id)→boolean / markExpired(id)`；单测覆盖 `casTransition` 返 0/1 与 `existsPending`
- [x] T007 `domain/repository/AppRepository.java` + `infra/.../AppRepositoryImpl.java` 增 `setApprovalPolicy(Long appId, Integer keyIssue, Integer quotaIncrease)`（LambdaUpdateWrapper 显式覆盖两列，仿 setBudget）；`GwAppDO` 补两列 + `GwAppTranslator` 映射；单测（新列往返，仿 `GwUsageGovernanceColumnsTranslatorTest`）
- [x] T008 `domain/entity/App.java` 补 `approvalKeyIssue/approvalQuotaIncrease` 字段 + `requiresApprovalForKeyIssue()/forQuota()` 谓词；`boot/.../integration/*` 九个 IT 类 schema 清单 `loadSchema` **追加 `V5__approval_workflow.sql`**（批 3a 实弹教训强制项，九文件逐个核对）
- [x] T009 错误码：`domain/.../GatewayBizError.java` 增 `APPROVAL_STATE_INVALID("BIZ-7010","申请状态非法（非待批或已领取/已处理）")`；`docs/错误码登记.md` 登记

**Checkpoint**：地基就绪——四故事可并行

---

## Phase 3: User Story 1 - 接入申请闭环 (P1) 🎯 MVP

**Goal**：需审批项目签发转申请→批准→领取即签发→一次性明文。
**Independent Test**：门槛开项目申请→批准→领取→明文实调 /v1 成功；门槛关项目仍即时（quickstart §2）。

- [x] T010 [P] [US1] RED：`service/.../ApprovalServiceIssueTest.java`——提交受门槛门控建 PENDING 单不签发、非门槛项目即时、领取执行签发归属=申请人且仅一次（CAS claimed）、领取时申请人失效/项目停用→拒绝、重复领取 BIZ-7010、并发双批仅一生效
- [x] T011 [US1] GREEN：新建 `service/service/ApprovalService.java` + `impl/ApprovalServiceImpl.java`：`submitKeyIssue(appId,签发参数)`（读 `app.requiresApprovalForKeyIssue()` 分流）、`approve/reject`（KEY_ISSUE 走 APPROVED+claim_expire_at，不动密钥）、`claim(id)`（`issueKey` 内核签发→`setClaimed` CAS）、`cancel(id)`；guard 射程全覆盖；TransactionTemplate 编程式
- [x] T012 [US1] `web/controller/PortalController.java` 触：`/portal/keys/issue` 返回 `IssueOutcomeRes{mode,...}` 分流（`data/` 委托 ApprovalService）；`/portal/approvals/mine|cancel|claim` 新端点（@ZoneSignCheck+@RequireRole MEMBER+@Audited+@Operation/@Schema）
- [x] T013 [US1] `web/controller/ApprovalController.java` 建：`/approvals/page|approve|reject|pending-count`（KEY_ISSUE 生效），`@ZoneSignCheck(requireLogin=true)`+`@RequireRole{PA,TA,RO}`（page/count 含 RO，approve/reject 仅 PA/TA 方法级收窄）+范围 `ActorContext.inScope`；`boot/.../integration/ApprovalIssueWorkflowIT.java`（真库真 Redis 全闭环 + 领取→/v1 回环）
- [x] T014 [P] [US1] RED：`ui/pages/Approvals.test.tsx`（审批台列表/批准/驳回必填理由）+ `ui/pages/Portal.test.tsx` 扩（mode=REQUEST 提示、我的申请领取一次性明文）
- [x] T015 [US1] GREEN：`ui/pages/Approvals.tsx` 待批 Tab + 我的申请；`ui/pages/Portal.tsx` 签发按 `mode` 分岔（ISSUED 展示明文旧样式 / REQUEST 提示待批）；`ui/components/KeysDrawer.tsx` 签发同步 mode 分岔；`ui/api/client.ts` 新端点；1:1 对齐 T001 原型；tsc/build 零错

**Checkpoint**：US1 独立可演示（接入闭环）

---

## Phase 4: User Story 2 - 提额申请闭环 (P1) 🎯 MVP

**Goal**：配额/预算上调经批准后项目字段实际更新生效。
**Independent Test**：月配额 100 万→提额申请 300 万→批准→读值=300 万（治理随变）；驳回保持原值（quickstart §3）。

- [x] T016 [P] [US2] RED：`service/.../ApprovalServiceQuotaTest.java`——提额提交读现值入 payload、`desired≤current`/field 非白名单/≤0 BIZ-4001、批准→`AppRepository` 改目标字段=申请值、驳回不改值、同字段在途去重
- [x] T017 [US2] GREEN：`ApprovalServiceImpl` 补 `submitQuota(appId,field,desired,reason)`（读现值、白名单 MONTHLY_QUOTA/DAILY_QUOTA/BUDGET、上调校验）与 `approve` QUOTA_INCREASE 分支（CAS 成功者 `AppRepository.update`/专用 setter 改字段，与状态转移同事务）；`request/QuotaSubmitReq.java`（@Valid @NotBlank reason @Size≤256）
- [x] T018 [US2] `web/controller/ApprovalController.java` 增 `POST /approvals/quota-submit`（MEMBER/TA/PA）；`boot/.../integration/ApprovalQuotaWorkflowIT.java`（提额→批准→查库值断言 + 预算提额联动批 3a 灯）
- [x] T019 [P] [US2] `ui/pages/Approvals.tsx` 提额载荷「现值→申请值」对比渲染 + 提额提交入口（项目详情/门户）；测试

**Checkpoint**：US1+US2 独立可用（两类申请闭环）

---

## Phase 5: User Story 3 - 门槛配置 (P2)

**Goal**：按项目配「签发/提额需审批」开关，默认关，即时生效，在途不受影响。
**Independent Test**：切换开关→后续签发走即时/申请两路；开→关后在途申请仍在审批台可处理（quickstart §4）。

- [x] T020 [P] [US3] RED：`service/.../AppApprovalPolicyTest.java`——setApprovalPolicy 两列覆盖、null 保持、关门槛在途申请保留、开门槛后新签发转申请
- [x] T021 [US3] GREEN：`service/service/AppAdminService.java(+Impl)` 补 `setApprovalPolicy(req)`（范围 `assertTeamScope`、落库、失效相关缓存）；`request/AppApprovalPolicyReq.java`（appId + keyIssue?/quotaIncrease? Boolean）
- [x] T022 [US3] `web/controller/AppController.java` 增 `POST /apps/approval-policy`（PA/TA，@Audited approval_policy）+ `AppRes` 回显两门槛；`ui/pages/Apps.tsx` 项目行/详情门槛开关 + `Approvals.tsx` 无在途丢失断言；测试

**Checkpoint**：门槛闸门可用（渐进增强、默认零感知）

---

## Phase 6: User Story 4 - 审批工作台与站内徽标 (P2)

**Goal**：筛选/分页/角色范围 + 批准/驳回闭环 + 站内待批徽标。
**Independent Test**：≥500 条分页 ≤2s、角色范围过滤、徽标计数随处理回落（quickstart §6）。

- [x] T023 [P] [US4] RED：`service/.../ApprovalScopeTest.java`——pageByScope 按 teamIds/类型/状态过滤、PA 全量/TA 限本团队/RO 只读、pending-count 与库一致、服务端分页无截断（FR-015/SC-005）
- [x] T024 [US4] GREEN：`ApprovalServiceImpl` 补 `page(req)`（范围装配）+ `pendingCount()`（复用 pageByScope count）；`ApprovalController` 端点接真实范围
- [ ] [US4] `boot/.../integration/ApprovalRbacScopeIT.java`（跨团队 approve BIZ-4003、RO approve 拒、MEMBER 无审批台）
- [x] T025 [P] [US4] `ui/components/Shell.tsx` 待批徽标（`/approvals/pending-count` 30s 轮询，0 不显示）+ `ui/pages/Approvals.tsx` 完善筛选/分页/状态标签；`Approvals.test.tsx` 覆盖徽标回落与筛选；SC-001 屏数走查

**Checkpoint**：审批可运营（工作台 + 徽标）

---

## Phase 7: Polish & Cross-Cutting

- [x] T026 `scripts/e2e.sh` 增第 12 段：接入闭环（申请→批→领→/v1 实调）+ 提额闭环（申请→批→读值），含门槛开/关对照；全链复跑真实 zhipu
- [x] T027 [P] 文档同步：AGENTS.md 批 3b 台账条目、docs/错误码登记.md 复核（BIZ-7010）、docs/部署指南.md 增审批门槛节、CHANGELOG Unreleased 追加 3b 段
- [ ] T028 全量回归：`mvn clean test`（470 基线 + 本批新增全绿）+ ArchUnit 七条 + 门户/KeysDrawer/Approvals/Shell 前端全绿 + tsc/build 零错；静态自查（Controller 零 catch/零 MDC/无实体泄漏/guard 覆盖 16 类/JsonUtil 收口/@Audited 补齐）
- [ ] T029 运行时实证：门槛默认关既有 e2e 十一段逐字节不变（SC-002）；门槛开两闭环；并发双批幂等；越权矩阵；浏览器走查（登录→门槛设置→申请→审批→领取→徽标）留痕 `.superpowers/sdd/2026-12-22-approval-workflow/`
- [ ] T030 终审自评（无子 agent，整分支 review 005）：状态机/CAS 幂等/明文一次性/申请人有效性/门槛默认关四红线逐项核 → 修复 → 收口

---

## Dependencies & Execution Order

- Setup（T001–T002）无依赖；T001 原型是 UI 任务（T014/015/019/022/025）定稿前提
- Foundational（T003–T009）**阻塞全部故事**：T003→T005/T007；T004→T005；T006/T007 依赖 T005；T008→T011/T017/T021；T009→T011
- 故事间：**US1 ⟂ US2**（共用 ApprovalService 骨架，US1 建、US2 扩；同文件需串行 T011→T017）；US3 独立（T021 复用 AppRepository）；US4 依赖 US1+US2 的申请数据才有意义（但代码可并行，page/count 在 T013 已有雏形，US4 完善）
- 建议：Foundational → US1 → US2 → {US3, US4} → Polish
- 每个 RED（T010/016/020/023）先失败后 GREEN；Check 门槛默认关红线在 T028/T029

## Parallel Example

```bash
# Foundational 并行：T004 | T005(依赖T003) 后 T006 | T007 | T008 | T009
# US1 测试并行：T010（服务）| T014（前端）不同文件
```

## Implementation Strategy

- **MVP = Phase1–2 + US1 + US2**：两类申请闭环即评审核心产出，可先定版演示
- **US3 门槛/US4 工作台 = 治理与运营**：门槛默认关闭可分次灰度上线
- 每任务后提交；每 Checkpoint 停线独立验证（quickstart 对应节）

## Notes

- 全程守 plan.md 宪法闸十条；**明文一次性**（领取即签发，不落库）为硬约束
- IT 九 schema 清单 +V5 为强制项（T008），漏加=集成假绿（批 3a 根因教训）
- 与批 4 审计衔接：本批所有写端点已 `@Audited`，批 4 切面落地后自动纳管（FR-014），无额外耦合
- 密钥续期/模型准入 = 后续批，非目标（FR-016）
