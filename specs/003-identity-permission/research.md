# Phase 0 Research: 身份与权限（批 2）

> 代码基线：`.worktrees/batch1-open-source-adoption`（批 1 分支，suite 1.0.1 公开发布线）。所有结论均以读到的实际代码/手册为准，标注来源。

## D1 身份源集成：直连开放平台 REST，不引 SDK

**Decision**: 飞书/企微/钉钉三家的认证与通讯录能力全部走各自开放平台 HTTP API 直连（复用既有 HTTP 栈；响应 fastjson2 解析），三家协议差异收敛在 `infrastructure/identity` 包的三个适配器内，对 service 只暴露 domain SPI `IdentityAuthProvider`（`exchangeIdentity(code)` 认证换人 + `listDepartments()/listUsers()` 通讯录）。

**Rationale**:
- 总纲 9.1 禁 jackson；三家官方 SDK（feishu-open-api / wecom SDK / dingtalk-sdk）无一例外传递 jackson/自有序列化，引入即违反门禁，反序列化还要再适配。
- 项目已有上行适配器先例（`ZhipuUpstream/DeepseekUpstream/…` 直连 REST + fastjson2），身份源适配器完全同构，量级更小。
- 三家 API 均为公开稳定契约，用到的端点面窄（OAuth 换 token + 用户信息 + 部门/成员列表分页），自建适配器成本低。

**Alternatives considered**:
- 官方 SDK：依赖面失控（jackson 违禁）+ 版本维护被动 → 拒绝。
- 只做 OIDC 通用接入：企微/钉钉均不是标准 OIDC（自研签名/token 语义），通用层覆盖不了通讯录 → 拒绝。

**三家端点对照**（实现时以各家开放平台当日文档为准；适配器内钉住字段映射）：

| 能力 | 飞书 | 企微 | 钉钉 |
|------|------|------|------|
| 应用凭据 | app_id + app_secret | corpid + corpsecret（按 agent） | app_key + app_secret |
| 服务端凭据 | app_access_token（/auth/v3/app_access_token） | access_token（/cgi-bin/gettoken） | 无独立服务端 token（接口用 app_token） |
| 网页登录授权 | 授权页跳转 → code → /authen/v2/oauth/token 换 user_access_token | /connect/oauth2/authorize → code → /cgi-bin/auth/getuserinfo 得 userid | 扫码登录 login.dingtalk.com/oauth2/auth → authCode → POST /v1.0/oauth2/userAccessToken |
| 登录者信息 | /authen/v1/user_info（open_id/union_id/手机号/邮箱） | getuserinfo 返回 userid；用户详情 /cgi-bin/user/get（手机号/邮箱） | GET /v1.0/contact/users/me（unionId/手机号/邮箱） |
| 通讯录部门 | /contact/v3/departments（按父节点分页） | /cgi-bin/department/list（全量） | /contact/v1.0/departments（分页） |
| 通讯录成员 | /contact/v3/users/find_by_department（分页） | /cgi-bin/user/list?department_id（分页） | /contact/v1.0/users?dept_id（分页） |
| 人员稳定标识 | union_id（跨应用一致） | userid + unionid（绑定了开发者账号才有） | union_id |

**测试策略**：集成测试以 stub `IdentityAuthProvider` Bean 驱动（不引 mock-server 依赖）；三家真实联调作为 quickstart 的手测场景（凭据由部署方持有）。

## D2 OAuth 回调保持签名链全覆盖：前端中转

**Decision**: 授权回调重定向回**前端路由** `/login/callback?source=feishu&code=…`；前端取 code 后走既有签名通道调 `POST /auth/oauth/login {source, code}`（Req extends BaseRequest，签名链自动附加）。

**Rationale**: 服务端直接接回调（`/api/admin/v1/auth/oauth/callback`）无法携带 MD5 签名头（重定向来自厂商服务器），必然产生管理面免签名端点，破坏"签名链全覆盖"基线（AGENTS.md 裸调矩阵 49 端点全 401 的既有验收）。前端中转让 code 交换仍是一次普通的签名 POST；code 是一次性短期凭据，经浏览器中转不放大风险（浏览器本来就持有签名 secret，见既有 owner 决策登记）。

**Alternatives considered**: 服务端直收回调（免签名端点 + state 参数防伪）→ 引入签名链豁免口，违背既有安全基线 → 拒绝。

## D3 管理员 → 成员：新建 gw_member，gw_admin_user 退役

**Decision**: 新建 `gw_member`（含 name/phone/email/global_role/source/password_hash），Flyway V3 把 `gw_admin_user` 全部行迁移为 `global_role=PLATFORM_ADMIN, source=LOCAL` 的成员后**删除旧表**；domain `AdminUser/AdminUserRepository` 退役，登录链改读 MemberRepository；`AdminUser` 的 username 唯一键由 gw_member.username 唯一键继承（存量管理员用户名密码原样保留，升级后直接可登录）。

**Rationale**: 成员需要 phone/email/source/global_role 四组新列 + 手机/邮箱唯一键，gw_admin_user 只有 4 列，原地加列会让"管理员表"与"成员表"语义长期混淆；DD 分层下实体改造是常规迁移。批 1 design §5.6 已预告"批 2 引入成员账号后，这个机制退役或收编"。

**Alternatives considered**: gw_admin_user 加列复用 → 语义混淆 + 缺唯一键约束改造繁琐 → 拒绝。保留双表并存 → 两处登录态、两处启停 → 拒绝。

**向导接管首管理员**：`GatewayStartupRunner → StartupOrchestrationService` 编排中，`FirstAdminAppService.ensureFirstAdmin`（环境变量引导）**保留但语义收窄**为"零成员且显式配置了初始密码时创建"——与初始化向导（零成员时控制台可用）是同一前提的两条路：静默部署（容器/CI）走环境变量，交互部署走向导；两者都受"成员表非空即跳过/拒绝"守卫保护，环境变量永不覆盖已改密码（既有行为保持）。

## D4 应用 → 项目：语义升级，物理契约不动

**Decision**: `gw_app` 表与 `/apps/**` REST 路径、AppReq/AppRes 字段名**全部保持不变**（契约零破坏）；在 gw_app 上加 `team_id` 列（V3 回填默认团队），domain/前端界面文案与新增接口语义统一用"项目（Project）"。前端导航「应用与密钥」更名「项目与密钥」。

**Rationale**: 评审定向"团队、项目、密钥三层"是语义合并（应用=项目层），不是新建并行实体；物理改名（表名/路径/字段）churn 巨大且对使用者零价值，还破坏 specs/001 起登记的契约基线与 e2e。

**Alternatives considered**: 表与路径整体改名 gw_project//projects/** → 全链 BREAKING 无收益 → 拒绝。

## D5 RBAC 模型：全局角色 + 团队内角色两层

**Decision**:
- `gw_member.global_role`：`PLATFORM_ADMIN / MEMBER / READ_ONLY`（全局三类）；
- `gw_team_member.team_role`：`TEAM_ADMIN / MEMBER`（团队内两类）；
- 四类规格角色映射：平台管理员=global PLATFORM_ADMIN；团队管理员=global MEMBER × 团队内 TEAM_ADMIN；普通成员=global MEMBER × 团队内 MEMBER；只读=global READ_ONLY（不依赖团队成员关系）。
- 强制点分层：**粗粒度全局角色**在 web 层新增 `@RequireRole` 注解 + `RoleCheckInterceptor`（签名链之后执行，`ZoneSecurityContext` 取 AdminSession → 查成员全局角色）；**团队范围校验**（团队管理员只能动本团队资源）在 service 应用服务内按命令对象携带的 `ActorContext` 校验（越权统一抛 `BusinessError.FORBIDDEN/BIZ-4003`）。
- 每请求直查成员与团队成员关系（管理面 QPS 低，两条索引查询），不加缓存——先正确后优化，热点出现再收口。

**Rationale**: 评审"至少四类"用最小固定枚举覆盖；全局角色放 session 载荷会话内过期（改角色不生效），放 DB 每请求读最简且即时。suite `@ZoneSignCheck` 的 `requireLogin` 已把"登录"与"签名"两步收口，RBAC 是第三步，注解风格与其一致。

**Alternatives considered**: 角色存 session 载荷 → 权限变更不即时、踢线成本高 → 拒绝；自定义角色表 → 评审四类固定即可，YAGNI → 拒绝。

**存量兼容**：`AdminSession(userId, username)` 的 rawJson 字段名是 suite 约定，`SessionTokenGatewayImpl` 载荷**只增不改**（新增 `globalRole` 字段），`AdminSession` record 加组件后 suite 侧反序列化兼容（fastjson2 多余字段忽略）；uid 解析、`/auth/me` 行为不变。

## D6 会话策略：suite 原生配置键，部署时可配

**Decision**: 会话时长与多端策略直接暴露 suite 既有键 `zone.middleware.security.token.ttl` / `token.multi-device`（yml/env，部署时配置），gateway 缺省维持现行 `2h + multi-device=false`（单端互斥）。文档（部署指南）写明两个键；不改 suite、不自研会话。

**Rationale**: FR-014 要求"可配置"落在部署配置面即满足（不同部署有不同答案：个人 demo 用长 TTL 多端、企业用短 TTL 互斥）；`ZoneTokenService` 在签发时读 Properties（读码确认），改配置即改行为，无需新代码。

**Alternatives considered**: 控制台运行时可改（settings 页 + 修改 suite Properties Bean）→ 变更其他库内部单例 Bean 属脆弱耦合，且 TTL 变更不影响已签发令牌、半生效状态易误导 → 拒绝，登记为后续候选（若 suite 提供运行时策略端口再接）。

## D7 身份源配置存储：新表 + AES-GCM 密文，不依赖 Nacos

**Decision**: 新表 `gw_identity_source`（type 唯一：FEISHU/WECOM/DINGTALK；enabled；config 凭据字段 AES-GCM 密文，复用渠道 ENCRYPTED 模式的 `LLM_GW_MASTER_KEY` 机制与 `AesGcm` 工具）；启停/配置经管理面 API 即时生效（内存态按需刷新），全新安装不依赖 Nacos 即可完成向导。

**Rationale**: 评审预决"动态配置改控制台系统设置、存库"；凭据是秘密，走与渠道凭据同一套密文机制（不新增密钥槽位）；Nacos 在全新安装是可选件（CORS 已有本地兜底），身份源不能依赖它。

**Alternatives considered**: 存 yml/环境变量 → 违反"控制台管理、即时生效"（FR-019）→ 拒绝；明文存库 → 凭据泄露面扩大 → 拒绝。

## D8 通讯录同步：SPI + 三适配器，手动 + 固定周期，报告落库

**Decision**: domain SPI `IdentityAuthProvider.listDepartments()/listUsers(dept)` 由三家实现分页拉全量；同步服务比对规则：
- 部门 → 团队：按 `gw_team(source, external_id)` 幂等 upsert；本地团队（source=LOCAL）不动；部门移除不删团队、只停用？
  ——**不**：部门消失时对应同步团队停用（可恢复），团队下项目不动（升级路径人工处理），停用报告可见。
- 成员 → 团队成员关系：按 `gw_login_identity(source, external_id)` 定位成员后重建团队归属（仅对该 source 创建的成员与关系生效）。
- 离职（通讯录缺失）：该 source 的成员置停用 + 全部密钥停用（复用 FR-008 链路）。
- 本地创建成员（无该 source 登录身份）不受影响。
- 触发：管理面手动 `POST /identity-sources/sync` + 服务端固定间隔调度（沿用 `AggregationService` 的调度模式，间隔为身份源配置字段，缺省 0=不自动）。
- 每次同步落 `gw_sync_run`（计数 + 耗时 + 错误摘要），列表页可查历史（SC-004 报告）。

**Rationale**: "部门即团队、离职即停用"是评审原文；报告落库让周期自动同步的结果可审计（手动触发能看返回体，自动同步没人看返回值）。

**Alternatives considered**: 增量 webhook 回调 → 各家订阅机制差异大且要求公网可达，内部部署常不可行 → 拒绝（全量比对简单可靠，几百人规模毫秒级）。

## D9 账号合并：登录时 phone/email 归一绑定

**Decision**: 外部登录解析出 `external_id + 手机号/邮箱` 后：
1. `gw_login_identity(source, external_id)` 命中 → 直接进对应成员；
2. 未命中 → 按手机号/邮箱匹配 `gw_member`：恰好一条 → 自动建登录身份绑定并进入该成员（FR-032）；零条 → 新建成员（source 即该身份源）+ 绑定；多条（脏数据）→ 拒绝登录返回 BIZ-4005 冲突文案，提示管理员处理；
3. 管理员可在成员详情绑定/解绑登录身份（`/members/identities/bind|unbind`）；解绑后同一外部身份再登录走第 2 步重新裁决。

**Rationale**: 评审原文"按手机号或邮箱合并成一个成员"；自动绑定在"恰好一条"时无歧义，多命中拒绝人工裁决避免静默错并（FR-034）。

**Alternatives considered**: 全部人工确认合并 → 首次登录体验断裂 → 拒绝；以 union_id 跨源合并 → 企微 unionid 需绑定服务商且不可靠 → union_id 仅作登录身份冗余列，不作合并键。

## D10 不限量：分页钳制统一 + 名称拼装收口

**Decision**:
- 身份域实体（团队/项目/成员/密钥）仓储分页钳制从写死 `Math.min(size, 500|200)` 统一放宽为 `Math.min(size, 1000)`（服务端自保护上限），前端分页器最大 100/页 → 全量数据分页可达（SC-006）；渠道/模型/路由钳制**不动**（不在本批实体范围）。
- 密钥列表、项目列表的名称拼装（默认路由名、成员名等）按页内 id 批量查询（`selectBatchIds` 语义），不做全表拉取。

**Rationale**: "写死上限"实际是分页 size 钳制（读码确认：AppRepositoryImpl 等 5 处 `Math.min(q.size(), 500|200)`）——它限制的是单页大小而非总行数；真正"显示不全"风险在拼装路径全表拉取。两者分别收口即可。

**Alternatives considered**: 完全去钳制 → 失去滥用保护 → 拒绝（1000/页足够任何浏览场景）。

## D11 setup 窗口安全：签名 + 零成员守卫

**Decision**: `/setup/*`（status GET / admin POST / identity-source POST）类级 `@ZoneSignCheck`（仅签名免登录态，同 `/auth/login` 模式），服务端所有写端点前置"成员表为空"守卫——非空一律 `BusinessError.FORBIDDEN/BIZ-4003` 拒绝。初始化窗口在第一名成员产生后自动关闭。

**Rationale**: 批 1 评审否决"未登录可调用的初始化接口"的理由是"管理员已存在后被再次调用"——零成员守卫正是该缺口的结构化解法；签名链仍全覆盖（secret 随前端包公开是既有 owner 决策，防篡改/防重放边界不变）。`GET /setup/status` 为免登录读端点（前端首屏判断是否进向导），同样仅签名。

**Alternatives considered**: 服务端直收（免签名）→ 违反签名全覆盖基线 → 拒绝；要求临时安装令牌 → 向导体验断裂，开源首装场景无运维者参与 → 拒绝。

## D12 密钥归属与签发人升级：列扩展 + 语义收口

**Decision**:
- `gw_api_key` 增 `owner_member_id BIGINT NULL`、`issued_by_member_id BIGINT NULL`（均空=系统签发，如 Playground 种子/演示数据）；
- 展示语义：`ownerDisplay = owner_member_id → 成员姓名；否则 → 存量 owner 文本`（历史手填值完整保留，spec FR-003）；
- `POST /keys/owner` 升级为成员移交（owner 必须是名册成员，旧自由文本入口退役）；管理面/门户签发一律落 `owner_member_id + issued_by_member_id`；
- 数据面鉴权链零改动（owner 列不参与认证）。

**Rationale**: FR-003/FR-009/FR-016 的最小落地面；"签发后归属不可改"既有不变式升级为"归属只在移交端点变化"，语义更严。

## D13 调度与测试基设

- 同步调度沿用 `AggregationService` 同款 Spring 调度模式（bootstrap 已启用调度；间隔读身份源配置，不引 xxl-job/quartz）。
- 集成测试：沿用隔离参数（`-Dgw.it.db-name/-Dgw.it.redis-db`）+ 静态 `@BeforeAll` + 禁虚拟线程；身份源用 stub Bean（D1）；新增用例错开 `-Dgw.it.db-name=zone_llm_gateway_test_b2 -Dgw.it.redis-db=11`（并行会话约定）。
- 前端：vitest 既有栈（jsdom + @testing-library），向导/门户/名册行为用例；antd portal 组件手动清理沿用 setup.ts 约定。
- e2e：`scripts/e2e.sh` 登录段不变（admin 即成员，`/auth/login` 形状不变），新增向导冷启段、RBAC 403 矩阵段、门户签发+数据面调用段；真实身份源联调不在 e2e（外部凭据不进 CI）。

## 遗留边界（登记不动，防误伤）

- 管理操作审计存储与审计页 = 批 4（12-05 批次 owner 已接受零留存）；本批只保证写操作可归属（created_by/issued_by）。
- 公平使用/按人限流 = 批 3；本批成员建钥沿用项目既有约束。
- 统计页按团队/成员维度报表 = 批 3；本批只落归属关系与门户自助可见性。
- Nacos 退役/可选项化 = 独立 infra 批次；本批身份源不依赖它（D7），CORS 本地兜底已保证全新安装可用。
- 渠道/模型/路由列表 size 钳制不在本批实体范围（D10）。
