# Tasks: 管理操作审计（批 4）

**Input**: Design documents from `specs/006-operation-audit/`

**Prerequisites**: plan.md, spec.md（4 故事 P1×2/P2×2）, research.md（D1–D9）, data-model.md（约束真源）, contracts/admin-api.md, quickstart.md

**Tests**: INCLUDED（owner 固定期望，逐故事 TDD RED→GREEN）。

**Path 简写**：同批 3a（`domain/` `infra/` `service/` `web/` `boot/` `ui/`）。**注意**：批 3b（specs/005）先合入时，本批 `@Audited` 补齐范围含审批端点；若并行执行以实际分支端点为准。

## Phase 1: Setup（共享）

- [ ] T001 原型定稿 `prototype/pages/audit.html`（v6 令牌）：筛选条（时间/操作者/动作/资源类型/结果/关键词）+ 列表（时间倒序、结果色标、系统身份徽标区分）+ 明细弹层（掩码摘要全文 + traceId 互查提示 + 无编辑删除入口）+ 导出钮；密表宽度纪律自检
- [ ] T002 基线登记：`cd server && mvn clean test -Dgw.it.db-name=zone_llm_gateway_test_b4 -Dgw.it.redis-db=13` 与 `cd web && pnpm test` 全绿存档（注意单端互斥：验证期勿并发登录）

---

## Phase 2: Foundational（阻塞前置）

- [ ] T003 `boot/src/main/resources/db/migration/V6__operation_audit.sql`：建 `gw_admin_audit`（列/索引按 data-model.md §1，DATETIME(3)+四索引）；九 IT 类 schema 清单同步追加 V6（批 3a 教训强制项）
- [ ] T004 领域端口：`domain/gateway/AuditSink.java`（record(AuditEntry)/droppedCount()）+ `domain/valueobject/AuditEntry.java`（record 全要素，不可变）
- [ ] T005 [P] DO/Mapper/Translator/仓储：`infra/persistence/dataobject/GwAdminAuditDO.java`（规则 7 后缀）+ mapper + translator（fastjson2/JsonUtil）+ `domain/repository/AdminAuditRepository.java` + `infra/.../AdminAuditRepositoryImpl.java`（batchInsert/pageByFilter/countByIdRange/deleteOlderBatch(before, limit)）；单测含 pageByFilter SQL 段断言（TableInfo 预热）
- [ ] T006 [P] 掩码器：`infra/audit/AuditMasker.java` RED（data-model.md §4 双层规则：字段名黑名单含 password/plaintext/credential…、值形态 sk-llm-32hex/bcrypt/长 hex、截断 `_truncated`、`sk-xx…yy` 展示态保留）→ GREEN
- [ ] T007 `infra/audit/AuditRecorderImpl.java`（实现 AuditSink：有界队列 `queue-capacity`/微批 `batch-size`+`flush-interval-ms`/`enabled` 退位/丢弃计数；**MeterCollector 同构**含 start/stop 排空）+ `common/config/GatewayProperties.java` Audit 配置块（data-model.md §2）；单测：入队满丢弃计数、stop 排空、enabled=false 只计数
- [ ] T008 `web/audit/AuditAspect.java`：环绕 @Audited——成功后取 args（掩码+截断）+ 返回 `ZoneResult.data` 提 `resourceIdField` 作 resource_id，异常路径 result=FAIL+code 后**原样重抛**；actor 从 ActorContextHolder（无=SYSTEM）；ip/trace/req；`boot` 装配核对（CGLIB 代理对 final 方法陷阱）；单测：成功/异常双录、异常不吞、actor 两态

**Checkpoint**：地基就绪——一条写操作已自动落库

---

## Phase 3: User Story 1 - 写操作全量台账 (P1) 🎯 MVP

**Goal**：任何管理写操作留可归属台账，失败亦录，业务不受审计故障影响。
**Independent Test**：代表性操作（建/删败/签发/改凭据）逐条命中 + 掩码 grep 零命中 + 故障演练（quickstart §2）。

- [ ] T009 [US1] RED：`infra/audit/AuditRecorderIT.java`+`web/audit/AuditAspectTest.java` 扩——FAIL 结果带 code、summary 无秘密、截断、并发操作不串行
- [ ] T010 [P] [US1] `@Audited` 补齐批 1 六控制器语义复核（24 处 action/resourceType 命名一致性）+ `web/controller/AppController.java` 等遗漏写端点核对；单测断言注解存在性抽公共 `AuditedContractTest` 入 T019
- [ ] T011 [US1] 监控接面：`service/.../MonitorAppServiceImpl.java` 快照 +`droppedAudits`（AuditSink.droppedCount）+ `response/` 字段 + 测试
- [ ] T012 [US1] IT：`boot/.../integration/OperationAuditIT.java`——真库执行 create/update/delete 各一（含一失败）→ 查 `gw_admin_audit` 断言 actor/动作/结果/trace 齐 + 签发响应明文不落库全表扫

**Checkpoint**：台账捕获独立可用（查库即答）

---

## Phase 4: User Story 2 - 审计查询页 (P1) 🎯 MVP

**Goal**：PA/RO 筛选/分页/明细/导出，无改删。
**Independent Test**：预置跨维数据 → 组合筛选精确 → CSV diff 页面 → 无改删入口（quickstart §3）。

- [ ] T013 [P] [US2] RED：`service/AuditQueryServiceTest.java`——筛选矩阵（时间缺省/跨度上限 BIZ-4001/actor/action/resourceType/resourceId/result/keyword）、size 钳 100、时间倒序+id 次键、detail 全量、export 行数=page total 与 5 万护栏
- [ ] T014 [US2] GREEN：`service/service/AuditQueryService.java(+impl)` + request/response（AuditPageReq/AuditRowRes/AuditDetailRes，@Schema/javadoc）
- [ ] T015 [US2] `web/controller/AuditController.java`：page/detail POST + `GET /audit/export.csv`（@ParameterObject+ResponseEntity<byte[]>+`@Audited export_audit_log` 自录例外）；`@RequireRole{PA,RO}` 越权矩阵测试；GET 白名单文档登记（docs/错误码登记.md 附注）
- [ ] T016 [P] [US2] RED：`ui/pages/Audit.test.tsx`（筛选联动重查/结果色标/系统徽标/明细致掩码展示/导出调用/RO 可见 MEMBER 不可见）
- [ ] T017 [US2] GREEN：`ui/pages/Audit.tsx` 1:1 T001 原型 + `ui/components/Shell.tsx` 菜单项（角色矩阵）+ `ui/api/client.ts`；tsc/build 零错

**Checkpoint**：「谁改了什么」≤3 次交互可答（SC-003）

---

## Phase 5: User Story 3 - 覆盖完备与保留期 (P2)

**Goal**：全写端点无遗漏 + 只读端点零误入 + 过期自动清。
**Independent Test**：端点清单对账（含红/绿双向）+ 保留期边界（quickstart §4）。

- [ ] T018 [US3] 存量标注补齐：批 2/3a 五控制器（teams/members/identity-sources/budgets + portal 写端点）逐一 @Audited（action 命名域评审：`update_team/delete_member/sync_identity/save_budget/set_key_limit/...`）；纯读端点**不加**
- [ ] T019 [P] [US3] RED→GREEN：`web/audit/AuditCoverageTest.java`——RequestMappingHandlerMapping 枚举管理面端点；只读白名单显式列出（逐条注释理由）；断言非白名单 POST 端点 100% 带 @Audited、白名单端点不带；**反向用例**：测试内临时反射构造无标注假端点验证红
- [ ] T020 [US3] `boot/job/AuditRetentionJob.java`：@Scheduled 每日批删 `created_at < now-retentionDays`（LIMIT 5000 循环、ZoneLog 条数留痕、retention 下限护栏）；单测边界（恰好到期/新于保留期/最小值防误清）

**Checkpoint**：安全感来自对账而非自觉

---

## Phase 6: User Story 4 - 认证事件审计 (P2)

**Goal**：登录成功/失败/锁定/登出/踢线留痕，零口令。
**Independent Test**：完整认证剧本后查事件四类齐、grep password 零命中（quickstart §5）。

- [ ] T021 [P] [US4] RED：`service/AdminAuthAuditEventsTest.java`——login_success/login_fail（含计数语义）/lockout_triggered/logout/session_revoked（互斥踢线与重置吊销可区分）经 AuditSink 发射且载荷无口令形态
- [ ] T022 [US4] GREEN：`service/.../AdminAuthAppServiceImpl.java` 显式发射（D4：不入切面序列化路径；锁定阈值既有逻辑旁挂事件）；`web/controller/AuthController` 登出路径补踢线区分
- [ ] T023 [US4] `ui/pages/Audit.tsx`：auth 资源类型筛选项与动作标签文案（登录/锁定/踢线）；测试补

**Checkpoint**：安全事件可回看

---

## Phase 7: Polish & Cross-Cutting

- [ ] T024 `scripts/e2e.sh` 第 13 段：管理写→查 `/audit/page` 命中→`/audit/export.csv` 全表 grep `sk-llm-[0-9a-f]{32}` 与 `$2a$` 零命中
- [ ] T025 [P] 文档：AGENTS.md 批 4 条目、部署指南「操作审计与保留期」节（enabled/retention 运维位）、CHANGELOG Unreleased、错误码登记复核（GET 白名单 +1 注记）
- [ ] T026 全量回归：后端（b4/db13 隔离）+ 前端全绿 + tsc/build；静态五项自查 + **SC-004 对照**：管理面写 20 次开/关审计（enabled 位）p95 差 <10% 实测留痕
- [ ] T027 浏览器走查（登录→菜单矩阵三角色→筛选/明细/导出→认证事件回看→RO 岗演示）留痕 `.superpowers/sdd/2026-12-22-operation-audit/`
- [ ] T028 终审自评（无子 agent，整分支 review 006）：只增不变式/掩码双层/无改删入口/失败录/故障不拖垮五红线逐项核 → 修复 → 收口

---

## Dependencies & Execution Order

- Setup → Foundational（T003→T005/T007；T004→T007/T008；T006→T008）→ **US1 → US2**（先有数据后有页）→ {US3, US4 并行} → Polish
- 与批 3b 关系：T018 若晚于批 3b 合并则含审批端点标注；IT 清单 T003 需含 V5+V6（合并序）
- 并行示例：Foundational T005/T006 文件互异可并；US2 T013/T016 测试并行

## Implementation Strategy

- **MVP = Phase1–2 + US1 + US2**：捕获+查询即批 4 主体价值（责任链闭合成环）
- US3 对账/保留期 = 制度化保障；US4 = 安全回看，均可灰度
- 每任务后提交；每 Checkpoint 停线验证（quickstart 对应节）

## Notes

- 硬约束：只增不改不删（FR-002）、秘密零出现（FR-003）、审计不拖垮业务（FR-004）——T028 终审五红线
- 查询自身不产审计、导出自录一条（spec edge 裁决已锁）
- 真实 CH traceId 互查演练依赖平台容器（拉起后补录，平台侧遗留既有登记）
