# Implementation Plan: 准入与提额审批流（批 3b）

**Branch**: `005-approval-workflow` | **Date**: 2026-12-22 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/005-approval-workflow/spec.md`

## Summary

在既有即时签发之上加一层**可配审批门槛**：项目开启门槛后，成员的「新密钥签发」转**接入申请**（批准后领取即签发）、配额/预算上调转**提额申请**（批准后项目字段实际更新）。统一 `gw_approval_request` 单表 + JSON 载荷 + `pending_flag` 部分唯一索引防重复；状态转移全部 CAS 保证「只生效一次」；批准后**不预发密钥**、领取动作即时签发以守住明文一次性安全模型。门槛默认关闭＝存量逐字节零变化。操作审计落点属批 4，本批只保证写操作可归属（`@Audited` 补齐）。

**Technical Approach**（详 research.md）：新表 V5 + `gw_app` 两布尔门槛列；`ApprovalService`（提交/审批/驳回/撤回/领取）状态机；生效动作复用既有 `issueKey` 内核与 `AppRepository.update`（提额）；门户/KeysDrawer 签发响应加 `mode` 判别分岔；审批台 = 新控制台页 + 站内待批徽标；数据面零变化。

## Technical Context

**Language/Version**: Java 21（后端六模块）；TypeScript 5 + React 18（控制台）

**Primary Dependencies**: Spring Boot 3.5.x · MyBatis-Plus 3.5.12 · fastjson2（禁 jackson）· zone-middleware-suite 1.0.1（ZoneResult/BIZ 码、`@ZoneSignCheck`、`@RequireRole`、ActorContext、TransactionTemplate）· React 18 + Vite 5.4 + antd 5

**Storage**: MySQL 8.4 共享实例 `zone_llm_gateway`（Flyway V5）· Redis db4（待批计数可选缓存，主用 DB 查询）；无新实例

**Testing**: JUnit5 + Mockito + ArchUnit 七条 + 真实 MySQL/Redis 集成（隔离 `-Dgw.it.db-name=zone_llm_gateway_test_b3b -Dgw.it.redis-db=12`，禁虚拟线程）· e2e（现十一段，本批 +第 12 段）· 浏览器走查 · vitest

**Target Platform**: 同项目（数据面+管理面 8215，控制台 5209/随 jar 静态）

**Constraints**: 无新端口/密钥/中间件；`/v1/**` 零变化；管理面动作式 POST + ZoneResult + `@ZoneSignCheck` + `@RequireRole` + GET 白名单纪律（本批预计 +0）；门槛默认关闭存量零感知（SC-002 红线）；明文一次性安全模型不得破坏（领取即签发）

**Scale/Scope**: 4 用户故事；后端约 +1 表 +2 列 +1 服务 +1 控制器（+门户扩面）；前端 +1 审批台页 + 门户/我的申请改造 + 徽标；迁移 1（V5）；IT 九 schema 清单同步（批 3a 教训）

## Project Structure

### Documentation (this feature)

```text
specs/005-approval-workflow/
├── spec.md · research.md · data-model.md · plan.md · quickstart.md
├── contracts/admin-api.md · contracts/portal-api.md
├── checklists/requirements.md
└── tasks.md            （/speckit-tasks 产出）
```

### Source Code (repository root)

```text
server/zone-llm-gateway-domain/
  entity/ApprovalRequest.java            （新：状态机谓词 PENDING→APPROVED/REJECTED；CAS 转移由仓储）
  repository/ApprovalRequestRepository.java （新：save/casTransition/pagePending/pageByApplicant/findById）
  valueobject/ApprovalType.java · ApprovalStatus.java （新枚举）
  repository/AppRepository.java           （触：+setApprovalPolicy；提额复用 update）

server/zone-llm-gateway-infrastructure/
  persistence/dataobject/GwApprovalRequestDO.java （新）
  persistence/mapper/GwApprovalRequestMapper.java （新）
  persistence/translator/GwApprovalRequestTranslator.java （新，载荷 fastjson2 收口 JsonUtil）
  persistence/repository/ApprovalRequestRepositoryImpl.java （新，cas UPDATE..WHERE status=PENDING）
  persistence/repository/AppRepositoryImpl.java （触：+setApprovalPolicy）

server/zone-llm-gateway-service/
  service/ApprovalService.java · impl/ApprovalServiceImpl.java （新：submit/cancel/approve/reject/claim/pendingCount，guard 射程全覆盖）
  service/impl/PortalAppServiceImpl.java （触：issueKey 门槛分流，返回 mode）
  request/ · response/  （新：ApprovalSubmitReq(接入由门户既有 issue 承载)/QuotaSubmitReq/ApprovalPageReq/ApprovalApproveReq/ApprovalRejectReq/ApprovalClaimReq/AppApprovalPolicyReq + ApprovalRowRes/ApprovalPageRes/IssuedOrRequestRes 判别体）

server/zone-llm-gateway-web/
  controller/ApprovalController.java （新：/api/admin/v1/approvals/*，@ZoneSignCheck+@RequireRole+@Audited+OpenApi）
  controller/PortalController.java （触：签发响应 mode；我的申请列表）
  controller/AppController.java （触：/apps/approval-policy 端点）

server/zone-llm-gateway-bootstrap/
  resources/db/migration/V5__approval_workflow.sql （新）
  src/test/**/integration/*.java （触：九 IT 类 schema 清单 +V5）

web/src/
  pages/Approvals.tsx （新：审批台/我的申请双 Tab）+ Approvals.test.tsx
  pages/Portal.tsx · components/KeysDrawer.tsx （触：mode 分岔提示 + 提额入口）
  components/Shell.tsx （触：待批徽标 30s 轮询）
  api/client.ts （触：新端点封装）

prototype/pages/approvals.html （新：v6 令牌，先定稿）
scripts/e2e.sh （触：+第 12 段两闭环用例）
docs/错误码登记.md · AGENTS.md （触：登记）
```

**Structure Decision**: 沿用批 3a 全栈单仓布局。审批台独立新页（非塞进门户）因其面向审批人（团队管理员/平台管理员/只读），与门户（申请人自助）视角不同；「我的申请」并入门户保持申请人一站式。生效动作严格复用既有签发/更新链路，不复制业务规则。

## Complexity Tracking

无宪法违例（见下门禁自检），不适用。

## Constitutional / Governance Check（对照总纲 + zone-coding-standards + 批惯例）

- [x] 端口/密钥/中间件：无新增（8215/5209/db4 复用；无新密钥槽）✅
- [x] JSON：fastjson2 + JsonUtil 收口，无 jackson；载荷读写经 translator 一处 ✅
- [x] DDD 六模块依赖方向 + ArchUnit 七条：ApprovalRequest 落 domain，仓储接口 domain、实现 infra，编排 service，控制器 web；`@Value/@Data` 实体框架纯净；DO `*DO` 后缀（规则 7）；web/service 不触 `domain.repository**/domain.entity**` 越界——生效动作调 `AppRepository`（service→domain 接口合规）✅（执行期 ArchUnit 首跑复核）
- [x] 管理面契约：动作式 POST、Req extends BaseRequest + @Valid、出参 Res 化无实体/Map/Void、错误码 BIZ 段（预计 +BIZ-7010 申请状态非法/不存在复用 BIZ-4004；门槛/载荷校验走 BIZ-4001；越权 BIZ-4003）✅
- [x] 鉴权：新 Controller 类级 `@ZoneSignCheck(requireLogin=true)` + `@RequireRole`；数据面 `/v1` 不签名不变 ✅
- [x] 事务：批准生效（改配额）与状态 CAS 同事务，用 TransactionTemplate 编程式（批 3a 规范），缓存/审计副作用移到提交后 ✅
- [x] 审计衔接：所有写端点补 `@Audited`（含批 2/3a 惰性覆盖核对），为批 4 铺路 ✅
- [x] 前端：原型先行 + 1:1 还原 + vitest + 密表宽度纪律 ✅
- [x] IT schema 清单：新迁移同步九个 IT 文件（批 3a 实弹教训，写入 tasks 强制项）✅
- [x] 门槛默认关闭＝存量零感知（SC-002），既有 e2e/门户签发测试回归红线 ✅

**违规判定：零违例。**
