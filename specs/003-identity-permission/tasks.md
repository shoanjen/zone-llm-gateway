# Tasks: 身份与权限（成员 · 团队 · 项目 · 角色 · 自助门户）

**Input**: Design documents from `/specs/003-identity-permission/`

**Prerequisites**: plan.md（必需）· spec.md（用户故事）· research.md（D1–D13 决策）· data-model.md（实体与 V3 迁移）· contracts/（admin-api-new / admin-api-consumed / frontend）· quickstart.md（七场景验证）

**Tests**: 本批包含全量测试任务（项目固定交付纪律：原型先行、前端 1:1 还原、后端全链路、全量化测试）。每故事先写测试（RED）再实现（GREEN）。

**执行约定**：
- 代码基线 = **master**（批 1 已合并推送，v1.0.0）；从 master 拉分支 `003-identity-permission`；
- **不使用子 agent**（owner 固定偏好，执行者自己直接读代码完成）；
- 集成测试全程带隔离参数 `-Dgw.it.db-name=zone_llm_gateway_test_b2 -Dgw.it.redis-db=11` + 禁用虚拟线程 + 静态 `@BeforeAll`（并行会话错开约定）；
- 每任务完成即提交（惯例：`feat(identity): ...` / `test(identity): ...`）。

## Format: `[ID] [P?] [Story] Description`

- **[P]**: 可并行（不同文件、不依赖未完成任务）
- **[Story]**: 所属用户故事（US1–US7，映射 spec.md）
- 描述带精确文件路径；字段约束以 `data-model.md` 的 `Entity.field` 为准（任务只写增量/收窄，不复述全文）

## Path Conventions

```text
server/zone-llm-gateway-{domain,infrastructure,service,web,bootstrap,common}/   # DDD 六模块（不变）
web/src/                                                                        # React 控制台
prototype/pages/                                                                # 原型（v6 令牌，先行）
scripts/e2e.sh · docs/ · AGENTS.md
```

---

## Phase 1: Setup

- [ ] T001 从 master 创建分支 `003-identity-permission`，跑基线确认：`cd server && mvn clean test`（273 绿基线）+ `cd web && pnpm test && pnpm build`（106 绿 + tsc/build 零错）
- [ ] T002 [P] 登记 batch 2 验证环境：集成隔离参数 b2/11（写入本文件头部约定处已备）、确认无其他并行执行者占用（`parallel-sessions` 约定）

**Checkpoint**: 基线全绿，分支就绪。

---

## Phase 2: Foundational（阻断全部故事）

**Purpose**: V3 迁移 + 身份域实体/仓储 + 登录链切成员表——所有用户故事的地基；完成前不得开始任何故事。

- [ ] T003 编写 `server/zone-llm-gateway-bootstrap/src/main/resources/db/migration/V3__identity_and_permission.sql`：严格按 data-model.md「Flyway V3 迁移清单」顺序——建 6 表（gw_team/gw_member/gw_team_member/gw_login_identity/gw_identity_source/gw_sync_run，含全部唯一键 `uk_team_code`/`uk_member_username`/`uk_member_phone`/`uk_member_email`/`uk_team_member`/`uk_login_identity`/`uk_identity_source_type`/`uk_team_source_ext` 与索引）→ 默认团队种子（code='default'）→ `gw_app.team_id`/`gw_api_key.owner_member_id`/`gw_api_key.issued_by_member_id` 加列并回填 → gw_admin_user 行拷贝为 gw_member（global_role=PLATFORM_ADMIN、source=LOCAL，name 暂以 username 充当）→ 团队成员关系回填 → `DROP TABLE gw_admin_user`。V3 落地即冻结（V2 checksum 教训：已应用迁移不可改任何字符）
- [ ] T004 [P] domain 实体 6 类：`server/zone-llm-gateway-domain/src/main/java/com/zone/llmgateway/domain/entity/` 新增 `Team`/`Member`/`TeamMember`/`LoginIdentity`/`IdentitySource`/`SyncRun`，按 data-model.md 实体定义落字段与业务方法（Member.isActive/recordLogin 等，风格对齐既有 AdminUser/App），枚举值内聚常量（`Member.global_role`：PLATFORM_ADMIN/MEMBER/READ_ONLY；`TeamMember.team_role`：TEAM_ADMIN/MEMBER；`IdentitySource.type`：FEISHU/WECOM/DINGTALK）
- [ ] T005 [P] domain 仓储接口：`domain/repository/` 新增 `TeamRepository`/`TeamMemberRepository`/`MemberRepository`/`LoginIdentityRepository`/`IdentitySourceRepository`/`SyncRunRepository`（MemberRepository 含 findByUsername/findByPhoneOrEmail/countEnabledPlatformAdmins/requireById（BIZ-4004）；分页复用 `PageQuery`/`PageResult`），并退役 `AdminUserRepository` 与 `AdminUser` 实体全部引用
- [ ] T006 [P] infra 表对象/映射/翻译 ×6：`infrastructure/persistence/dataobject/GwTeamDO|GwMemberDO|GwTeamMemberDO|GwLoginIdentityDO|GwIdentitySourceDO|GwSyncRunDO` + `persistence/mapper/Gw*Mapper` + `persistence/translator/Gw*Translator`（Gw 前缀 + DO 后缀，ArchUnit 规则 7）
- [ ] T007 infra 仓储实现 ×6：`infrastructure/persistence/repository/` 新增对应 `*RepositoryImpl`；身份域四域（team/member/key/app）分页钳制统一 `Math.min(size, 1000)`（data-model.md「关键查询路径」；channel/model/route 钳制不动）；`IdentitySourceRepositoryImpl` 凭据列 AES-GCM 加解密封装（复用 common `AesGcm` + `LLM_GW_MASTER_KEY`，同渠道 ENCRYPTED 模式，research D7）
- [ ] T008 [P] 既有实体加列贯通：`GwAppDO` 加 teamId、`GwApiKeyDO` 加 ownerMemberId/issuedByMemberId（data-model.md `App.team_id`/`ApiKey.owner_member_id`/`ApiKey.issued_by_member_id`），`GwAppTranslator`/`GwApiKeyTranslator` 与 domain `App`/`ApiKey` 实体同步加字段（ApiKey 归一方法不动：签发名归一/归属校验语义升级点在 T034 处理）
- [ ] T009 `domain/valueobject/AdminSession` 加 `globalRole` 组件 + `infrastructure/gateway/SessionTokenGatewayImpl` 签发载荷同步加 globalRole 键——userId/username 字段名为 suite rawJson 约定不可改名；存量会话（无该键）解析为 null（research D5）
- [ ] T010 登录链切成员表：`service/service/impl/AdminAuthAppServiceImpl.doLogin` 改读 `MemberRepository`（LOCAL 来源 + BCrypt + isActive + LoginGuardRepository IP 锁全部不变）；`service/service/impl/FirstAdminAppServiceImpl.ensureFirstAdmin` 改写为"零成员 + 已配初始密码 → 建 PLATFORM_ADMIN 成员 + 默认团队 + 团队成员关系"（`StartupOrchestrationService` 编排顺序不变，环境变量永不覆盖已改密码语义保持）；清除 AdminUser 残留引用，改写涉及 gw_admin_user 的既有测试，`mvn clean test` 全绿
- [ ] T011 [P] 错误码：domain 按 BIZ-7001（GatewayBizError）既有模式新增 BIZ-7004 IDENTITY_SOURCE_UNAVAILABLE / BIZ-7005 LAST_PLATFORM_ADMIN / BIZ-7006 IDENTITY_MERGE_CONFLICT / BIZ-7007 SETUP_NOT_AVAILABLE，同步登记 `docs/错误码登记.md`（contracts/admin-api-new.md §7）

**Checkpoint**: 升级库启动可登录（旧管理员 = 平台管理员成员），全部存量测试绿，数据面零变化回归过。

---

## Phase 3: User Story 1 — 团队与项目地基（P1）🎯 MVP

**Goal**: 团队 → 项目（应用演化为项目挂团队）→ 密钥三层归属 + 分页不限量，存量无损迁移。

**Independent Test**: 建 501+ 项目/201+ 密钥逐页浏览完整可达；存量应用升级后归入默认团队且密钥照常调用；团队 CRUD 与项目归属调整双向一致（spec US1 验收场景）。

- [ ] T012 [P] [US1] Req/Res：`service/request/TeamPageReq|TeamUpsertReq|TeamMemberRoleReq` + `service/response/TeamRes`（contracts §4 形状：id/code/name/status/source/memberCount/projectCount；@Schema 中文全量）
- [ ] T013 [US1] `service/service/TeamAdminService` + `impl/TeamAdminServiceImpl`：page/create/update/delete/set-member-role；不变式（data-model.md Team）：code 唯一 BIZ-4005、默认团队不可删、有项目或成员不可删 BIZ-4005（FR-006）；impl guard 兜底（定码透传/其余留痕重抛）
- [ ] T014 [US1] `web/controller/TeamController`：/teams/* 五端点，类级 `@ZoneSignCheck`（requireLogin=true）+ `@Tag`/`@Operation`/接口与 impl javadoc（@throws 只写实证定码）
- [ ] T015 [US1] 项目契约增量：`service/request/AppUpsertReq` 加 teamId、`service/response/AppRes` 加 teamId/teamName（`service/converter/AppConverter` 页内批量解析团队名，research D10 无全表拉取）；AppAdminServiceImpl create/update 校验 teamId 存在（BIZ-4004）
- [ ] T016 [US1] 分页钳制放宽落地：`infrastructure/persistence/repository/AppRepositoryImpl|ApiKeyRepositoryImpl`（data-model.md「关键查询路径」min(size,1000)）+ `AppPageReq`/`KeyPageReq` size 校验注解同步放宽
- [ ] T017 [P] [US1] 单测：`TeamAdminServiceImplTest`（唯一码/删除双守卫/默认团队保护/角色设置）+ infra 测试分页钳制断言（TableInfo 预热 getSqlSegment——MyBatis-Plus 纯单测坑）
- [ ] T018 [US1] 集成测试：teams CRUD 全链 + 存量应用回填默认团队断言 + 501 项目/201 密钥分页末页可达（隔离参数 b2/11；静态 @BeforeAll；禁虚拟线程）——先写后实现（RED）
- [ ] T019 [US1] 前端：`web/src/api/client.ts` teams API + `web/src/pages/Apps.tsx` 导航与页头更名「项目与密钥」、表格加团队列（列显隐可关，`gw.apps.columns` 约定对齐 channels 页）、新建/编辑弹窗加团队选择器（Field 组件风格，缺省自动带出默认团队——功能友好性约定）；原型 `prototype/pages/apps.html` 镜像同步
- [ ] T020 [P] [US1] 前端测试：团队列渲染/弹窗选择器带出/更名文案（vitest，mock /teams/page 与 /apps/page）

**Checkpoint**: 团队/项目/密钥三层归属 API+UI 可用；超量数据分页完整（SC-006）。

---

## Phase 4: User Story 2 — 成员名册（P1）

**Goal**: 成员成为正式数据：录入/启停/团队归属/移交/重置，停用级联停密钥踢会话。

**Independent Test**: 建成员→签发→停用（密钥立即 401、会话被踢）→启用（密钥仍停）→移交→最后平台管理员守卫拒绝（spec US2 验收场景）。

- [ ] T021 [P] [US2] Req/Res：`service/request/Member*Req` 9 个（Page/Upsert/Status/Teams/TransferKeys/ResetPassword/ChangePassword/BindIdentity/UnbindIdentity）+ `service/response/MemberRes|MemberDetailRes`（contracts §3 形状；@Valid 落 data-model.md `Member` 字段约束：username ≤32、密码 8–72 字节、phone/email 唯一提示、global_role 枚举校验）
- [ ] T022 [US2] `service/service/MemberAdminService` + `impl/MemberAdminServiceImpl`：page/detail/create/update/status/teams/transfer-keys/reset-password/change-password/identities bind+unbind；不变式（data-model.md Member）：手机/邮箱唯一 BIZ-4005、最后一个启用中 PLATFORM_ADMIN 不可停用/降级 BIZ-7005、只停用不物理删除（FR-011）；停用级联：`ApiKeyRepository.disableAllOfMember`（新增）+ `sessionTokenGateway.revokeAllForUser`（FR-008，秒级 SC-003）；移交改归属成员、历史用量不动（FR-009）；重置密码后吊销该成员全部会话
- [ ] T023 [US2] `web/controller/MemberController`：/members/* 全端点（requireLogin；change-password 本人语义、其余平台管理员语义——@RequireRole 标注在 T032 统一矩阵时补齐本任务先留 PLATFORM_ADMIN 注解）
- [ ] T024 [P] [US2] 单测：`MemberAdminServiceImplTest`（最后管理员守卫/唯一键冲突/级联停用调用链/移交计数/重置吊销）
- [ ] T025 [US2] 集成测试：成员全生命周期（spec US2 验收 5 场景逐条断言，含数据面 401 即时性 ≤1s）
- [ ] T026 [US2] 原型：`prototype/pages/members.html`（v6 令牌：成员/团队双 Tab 表格、操作弹窗 Field 组件风格中文+英文小注、停用确认弹层带密钥计数提示）
- [ ] T027 [US2] 前端：`web/src/pages/Members.tsx` + 路由/菜单「成员与团队」+ client.ts members API——成员表格（状态灯/姓名/账号/手机号/邮箱/全局角色/团队药丸/来源/最近登录/密钥数/操作）、操作弹窗族（新建/编辑/团队归属多选/移交双人选择/重置密码一次性展示/绑定登录身份）、团队 Tab（CRUD+成员角色）、停用确认计数弹层
- [ ] T028 [P] [US2] 前端测试：名册渲染/弹窗流/停用确认文案计数/团队 Tab CRUD（mock API）

**Checkpoint**: 名册全生命周期可用（含团队 Tab，UI 与 US1 API 汇合）。

---

## Phase 5: User Story 3 — 多人登录与四类角色（P1）

**Goal**: 四类角色权限矩阵生效、按人登录、签发人真实归属、会话策略可配。

**Independent Test**: 四角色按 contracts 场景 3 矩阵抽测——允许操作成功、越权一律 BIZ-4003；单端互斥/多端并存按配置切换（spec US3 验收场景）。

- [ ] T029 [US3] `web/auth/RequireRole` 注解 + `web/auth/RoleCheckInterceptor`：注册于 suite 签名拦截器之后（`WebConfig`）；`ZoneSecurityContext.currentUser(AdminSession.class)` → `MemberRepository.requireById` 查全局角色（session 载荷缺 globalRole 时兜底查库——research D5 存量会话兼容）；无会话直接放行（未登录语义交 requireLogin 401 链）；缺角色 BIZ-4003
- [ ] T030 [US3] `domain/valueobject/ActorContext`（memberId/username/globalRole/managedTeamIds）+ service 侧解析助手（入参对象化条款）+ 团队范围校验 helper `assertTeamScope`（TEAM_ADMIN 限 managedTeamIds，越权 FORBIDDEN）
- [ ] T031 [US3] `/auth/me` 扩展：`service/response/AdminMeRes` 加 name/globalRole/teams（`[{teamId,teamName,teamRole}]`，TeamMemberRepository 联查）+ AuthController.me（contracts/admin-api-consumed.md 受控增量：uid/username 原形保留）
- [ ] T032 [US3] 全管理面 Controller `@RequireRole` 矩阵标注（contracts/frontend.md 可见性表为准）：Apps/Channels/Providers/Routes/Stats/Monitor/CodeGen/DemoSeed/Keys（=App 内 keys 端点）/Team/Member/IdentitySource/Portal/Playground——只读角色可读禁写；普通成员仅 Playground+Portal；类级标注+方法级覆盖
- [ ] T033 [US3] 团队范围校验接线：TeamAdminService/AppAdminService/MemberAdminService（+后续 Portal）写路径接 `ActorContext.assertTeamScope`（平台管理员旁路；TEAM_ADMIN 仅本团队；越权 BIZ-4003）
- [ ] T034 [US3] 密钥签发人真实归属：`AppAdminServiceImpl.issueKey` 落 createdBy=当前操作成员 username + ownerMemberId/issuedByMemberId（缺省 owner=签发人，FR-016/FR-003）；`POST /keys/owner` 语义升级成员移交（owner=成员 id 字符串化，未知成员 BIZ-4004；FR-009）；`ApiKeyRes` 增量 ownerMemberId/ownerDisplay/issuedBy（ownerDisplay=owner_member_id→成员名，否则存量 owner 文本——contracts 受控增量）
- [ ] T035 [US3] 会话策略配置面：dev/test/prod yml `zone.middleware.security.token.ttl`/`token.multi-device` 显式键+注释（缺省维持 2h/单端互斥，research D6）+ `docs/部署指南.md` 两键说明
- [ ] T036 [US3] 单测：RoleCheckInterceptor/ActorContext/assertTeamScope；集成测试：RBAC 矩阵（contracts/admin-api-new.md 场景 3 表格逐格断言 200/BIZ-4003）+ 单端互斥踢线复证
- [ ] T037 [US3] 前端：`/auth/me` 类型扩展 + `web/src/components/Shell.tsx` 菜单角色可见性矩阵 + `client.ts` BIZ-4003 处理（message「无权限」不登出不跳转）+ `KeysDrawer.tsx` 归属控件改成员选择器（数据源 /members/page）
- [ ] T038 [P] [US3] 前端测试：菜单矩阵（mock /auth/me 三角色）+ 403 提示不跳登录

**Checkpoint**: 四角色矩阵全端点生效；签发人=真实成员；存量会话兼容（升级不踢线）。

---

## Phase 6: User Story 4 — 首次安装初始化向导（P1）

**Goal**: 全新部署零配置文件闭环：建超管 →（可选）配身份源 → 进入控制台。

**Independent Test**: 干净库启动 → 仅经 /setup 界面完成超管创建并登录 → initialized=true 后 setup 写端点全拒 BIZ-7007（spec US4 验收场景）。

- [ ] T039 [US4] `service/service/IdentitySourceAdminService` + `impl/IdentitySourceAdminServiceImpl`：save（type 唯一 upsert，凭据 AES-GCM 密文落 `gw_identity_source`，credential 传空保持现值）/test（连通性探测，BIZ-7004）/status/page（凭据只出掩码，contracts §5 形状）——外部连通探测经 T052/T053 的 SPI/客户端（本任务先行以 stub 接口边界落地，三适配器 US6 完整实现）；`web/controller/IdentitySourceController` 四端点（requireLogin + @RequireRole 平台管理员）
- [ ] T040 [US4] `service/service/SetupAppService` + `impl/SetupAppServiceImpl`：status（initialized=成员表非空）/admin（零成员守卫 BIZ-7007 → 建超管 + 默认团队 + 团队成员关系 + 签发会话返回 LoginRes）/identity-source（零成员守卫 + save + enable）——contracts §1 形状
- [ ] T041 [US4] `web/controller/SetupController`：GET /setup/status + POST /setup/admin + POST /setup/identity-source，类级 `@ZoneSignCheck`（仅签名免登录态，同 /auth/login 模式，research D11）
- [ ] T042 [US4] AuthController 增 GET /auth/identity-sources（仅签名免登录态；出参 `[{type, enabled, authorizeUrl?}]`——authorizeUrl 字段本任务置空/缺省，US7 T061 接通）
- [ ] T043 [US4] 集成测试：fresh 库向导全链（status=false → admin 建号即登录 → identity-source skipTest 跳过 → status=true → 再调写端点 BIZ-7007；环境变量首管理员与向导互斥复证——先写后实现 RED）+ SetupAppService 单测（守卫/幂等）
- [ ] T044 [US4] 前端：`web/src/pages/Setup.tsx` 三步向导（路由 /setup 免登录；步骤 1 建超管即时登录态；步骤 2 类型选择/凭据/redirect_uri 自动带出 origin——功能友好性约定/测试失败可跳过；完成页）+ 全局守卫（/setup/status initialized=false 时访问受控页 → 重定向 /setup；initialized=true 访问 /setup → 跳 /login）
- [ ] T045 [P] [US4] 前端测试：向导流程推进/中断刷新回向导（幂等）/已完成跳登录（mock /setup/*）

**Checkpoint**: 全新安装 ≤5 分钟不碰配置文件闭环（SC-001）；静默部署（环境变量首管理员）路径不回归。

---

## Phase 7: User Story 5 — 成员自助门户（P2）

**Goal**: 成员不经管理员：自建密钥、看自己/本团队用量余量、模型目录与接入示例。

**Independent Test**: 普通成员登录 → 门户建钥 → 数据面调用成功，全程无管理员；本团队外项目不可见（spec US5 验收场景）。

- [ ] T046 [US5] `service/service/PortalAppService` + `impl/PortalAppServiceImpl`：overview/keysPage/keysIssue/keysStatus/keysDelete/models/projects/codeSamples；范围校验（本人密钥或本人所属团队项目，越权 BIZ-4003；建钥强制 ownerMemberId=本人，FR-023/FR-024）；models 与数据面 /v1/models 同数据源（FR-026）——contracts §6 形状
- [ ] T047 [US5] `web/controller/PortalController`：/portal/* 八端点（requireLogin + @RequireRole 普通成员/团队管理员/平台管理员可见；GET /portal/projects、/portal/code-samples?projectId= POJO 绑定对齐 CodeSamplesQuery 先例）
- [ ] T048 [US5] 集成测试：门户范围矩阵（本团队外项目签发 BIZ-4003/他人密钥不可动）+ 签发 → 数据面调用成功闭环（先写后实现 RED）
- [ ] T049 [US5] 原型：`prototype/pages/portal.html`（v6：概览卡/密钥表格/模型目录/三语言示例弹窗）
- [ ] T050 [US5] 前端：`web/src/pages/Portal.tsx`（概览卡+配额进度复用既有令牌；密钥表格签发弹窗（项目选择器=本人所属团队）+启停+删除；模型目录表+「复制接入示例」复用既有示例弹窗组件）+ 路由 /portal + 菜单
- [ ] T051 [P] [US5] 前端测试：门户渲染/项目选择器范围/签发一次性明文流（mock API）

**Checkpoint**: 成员自助闭环（SC-002）。

---

## Phase 8: User Story 6 — 通讯录同步（P2）

**Goal**: 部门即团队、成员入队、离职自动停用（含密钥）；手动+周期；报告落库可查。

**Independent Test**: stub 通讯录（2 部门 5 人）一次同步生成对应团队/成员；移除一人再同步 → 该成员及密钥停用、报告计数正确（spec US6 验收场景）。

- [ ] T052 [US6] domain SPI：`domain/gateway/IdentityAuthProvider`（ping/exchangeIdentity/listDepartments/listUsers）+ 载荷 record（DirectoryDept/DirectoryUser/ExternalIdentity）——US4 的 test/save 已依赖此接口边界
- [ ] T053 [US6] infra 适配器：`infrastructure/identity/DirectoryRestClient`（fastjson2 解析 + 服务端 token 缓存 + 超时；research D1）+ `FeishuDirectoryClient|WecomDirectoryClient|DingtalkDirectoryClient` 三实现（端点对照 research D1 表，实现时以各家开放平台当日文档核对字段映射；不引 SDK）
- [ ] T054 [US6] `service/service/DirectorySyncService` + `impl/DirectorySyncServiceImpl`：全量比对（research D8 规则：部门→团队按 `uk_team_source_ext` upsert、部门消失→团队停用不动项目、成员→登录身份→团队归属重建、离职→停用+级联停密钥、本地创建不受影响）+ `SyncRunRepository` 报告落库 + 周期调度（sync_interval_minutes>0，AggregationService 同款调度模式）
- [ ] T055 [US6] IdentitySourceController 增 POST /identity-sources/sync（返回 SyncRunRes）+ POST /identity-sources/sync-runs/page（contracts §5）
- [ ] T056 [US6] 集成测试：stub IdentityAuthProvider 全链（建/多部门一人/离职停用密钥计数 keys_disabled/本地成员不动/外部接口异常 FAILED 且数据不变——先写后实现 RED）
- [ ] T057 [US6] 原型：`prototype/pages/identity-sources.html`（三卡片+测试连接+立即同步+历史表）
- [ ] T058 [US6] 前端：`web/src/pages/IdentitySources.tsx`（三卡片：启用开关/凭据掩码/redirect_uri 复制/同步间隔/测试连接/立即同步 + 同步历史表）+ 菜单（平台管理员可见）
- [ ] T059 [P] [US6] 前端测试：卡片渲染/保存流（凭据留空保持现值提示）/同步报告计数展示

**Checkpoint**: stub 全链过（SC-004 等价断言）；真实三家手测按 quickstart 场景 6（外部凭据可选）。

---

## Phase 9: User Story 7 — 账号合并（P3）

**Goal**: 一人多登录身份：手机号/邮箱归一合并，冲突拒绝人工裁决，管理员可绑定/解绑。

**Independent Test**: 同手机号先本地建后外部登录 → 进同一档案；冲突脏数据 → BIZ-7006 文案；解绑后再登重走裁决（spec US7 验收场景）。

- [ ] T060 [US7] `AdminAuthAppService.oauthLogin` + AuthController POST /auth/oauth/login（仅签名免登录态）：IdentityAuthProvider.exchangeIdentity → `LoginIdentityRepository` (source,external_id) 命中即登录；未命中按 `MemberRepository.findByPhoneOrEmail` 唯一命中自动绑定（FR-032）、零命中建成员+绑定、多命中 BIZ-7006（FR-034，research D9）；IP 锁复用
- [ ] T061 [US7] GET /auth/identity-sources 返回 authorizeUrl（后端按身份源配置拼装 authorize endpoint + clientId + redirectUri + state——redirectUri 即前端 /login/callback 路由）
- [ ] T062 [US7] 集成测试：合并三链（唯一命中自动绑定/零命中建档/冲突 BIZ-7006）+ T023 解绑端点联动（解绑→重登→重新裁决）（stub，先写后实现 RED）
- [ ] T063 [US7] 前端：`web/src/pages/LoginCallback.tsx`（读 ?source&code → POST /auth/oauth/login → 落 token 跳转）+ `Login.tsx` 身份源按钮（渲染 /auth/identity-sources 的 authorizeUrl 跳转；无启用源时不渲染）
- [ ] T064 [P] [US7] 前端测试：回调流成功/失败文案/按钮条件渲染

**Checkpoint**: US7 独立可测（stub）；真实 OAuth 手测按 quickstart 场景 6.3。

---

## Phase 10: Polish & Cross-Cutting

- [ ] T065 e2e 扩展：`scripts/e2e.sh` 新增向导冷启段（fresh 库；ADMIN_PASSWORD 环境变量流程保持）+ RBAC 403 矩阵段 + 门户签发→数据面调用段；现有九步全量回归（含数据面逐字段 SC-008）
- [ ] T066 [P] 文档收口：`docs/部署指南.md`（会话策略两键/三家身份源凭据获取指引/向导说明）+ `README.md` 快速上手切向导流 + `docs/错误码登记.md` 复核 BIZ-7004~7007
- [ ] T067 knife4j/javadoc 全量核对：新 Controller `@Tag`/`@Operation`、Req/Res `@Schema` 中文全覆盖、接口 javadoc @throws 只写实证定码（项目注释基线）
- [ ] T068 终验：quickstart.md 七场景逐条走查 + `cd server && mvn clean test` 全绿 + `cd web && pnpm test && pnpm build` 零错 + 浏览器走查（向导/门户/名册/身份源页/四角色菜单）
- [ ] T069 AGENTS.md 批 2 条目登记（交付后：范围/关键决策/验证数字/遗留边界）

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**：无依赖，立即可做
- **Foundational (Phase 2)**：依赖 Setup；**阻断全部故事**（T003 迁移 → T004/T005/T006 [P] 并行 → T007/T008 → T009/T010 → T011）
- **US1–US7 (Phase 3–9)**：全部依赖 Foundational；推荐顺序 US1 → US2 → US3 → US4 → US5 → US6 → US7（P1→P2→P3）
  - 真实耦合点（不影响独立可测性）：US2 团队 Tab 复用 US1 的 TeamAdminService；US3 拦截器标注覆盖 US1/US2/US4 建的 Controller；US4 向导复用 US6 才完整实现的 SPI（先以接口边界落地）；US5 范围校验复用 US3 的 ActorContext
- **Polish (Phase 10)**：依赖全部故事完成

### User Story 独立测试判据

| 故事 | 独立判据 |
|------|----------|
| US1 | 501/201 超量分页完整 + 存量回填默认团队 + 归属双向一致 |
| US2 | 停用秒级级联（密钥 401/会话踢）+ 移交 + 最后管理员守卫 |
| US3 | 四角色矩阵 200/BIZ-4003 逐格断言 + 单端互斥复证 |
| US4 | fresh 库向导闭环 + initialized 后写端点 BIZ-7007 |
| US5 | 本团队外 BIZ-4003 + 签发→数据面调用闭环 |
| US6 | stub 同步：离职停用计数/本地成员不动/失败不变 |
| US7 | 合并三链 + 解绑重裁决 |

### Parallel Opportunities

- Phase 2 内：T004/T005/T006/T008/T011 五路并行（不同文件）
- 各故事内：Req/Res 与单测先行任务均标 [P]
- 故事间（多人/多会话时）：US1 与 US2 可并行（TeamAdminService 与 MemberAdminService 不同文件；US2 团队 Tab 在 T027 才汇合）；US6 适配器与 US5 门户无交集可并行

---

## Implementation Strategy

- **MVP First**：Setup + Foundational + **US1**（地基）→ STOP 验证（分页/归属/存量无损）。建议最小可演示集再加 **US4**（向导）——开源使用者第一触点。
- **Incremental**：US2（名册）→ US3（角色矩阵生效，全端点标注一次收口）→ US5（门户）→ US6（同步）→ US7（合并）。
- **回归红线**：每个 Checkpoint 都跑数据面零变化断言（e2e 步骤 1–4.5 子集即可）；Foundational 后必须全量 `mvn clean test` 绿一次再进故事。

## Notes

- [P] = 不同文件、无未完成依赖
- 字段约束引用 `data-model.md`（`Entity.field`）；端点形状引用 `contracts/admin-api-new.md` §号；不做的事（边界）见 contracts §8 与 research「遗留边界」——任务里不要再发明范围
- 每故事 Checkpoint 处停一停，按 Independent Test 逐条验证再进下一故事
