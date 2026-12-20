# Implementation Plan: 身份与权限（成员 · 团队 · 项目 · 角色 · 自助门户）

**Branch**: `003-identity-permission` | **Date**: 2026-12-20 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/003-identity-permission/spec.md`

## Summary

把网关从"共享签名密钥 + 单管理员"升级为企业/团队多人的身份与权限体系：成员名册（正式数据）、团队 → 项目（应用演化为项目挂团队）→ 密钥三层归属、四类固定角色与按人登录、首次安装初始化向导、成员自助门户、飞书/企微/钉钉通讯录同步与账号合并，团队/项目/成员/密钥分页不限量。技术路线：在批 1 基线（suite 1.0.1 安全模块 + 签名鉴权链 + DDD 六模块）上扩展——新表 `gw_team/gw_member/gw_team_member/gw_login_identity/gw_identity_source/gw_sync_run`（Flyway V3，含 gw_admin_user 迁移退役与 gw_app.team_id 回填），身份源走各家开放平台 REST（不引 SDK，fastjson2 解析），OAuth 回调经前端中转保持签名链全覆盖，RBAC 粗粒度全局角色走 web 注解拦截、团队范围校验归 service，数据面 OpenAI 兼容零变化。

## Technical Context

**Language/Version**: Java 21 · Spring Boot 3.5.6 · Maven（多模块）；前端 TypeScript 5 + React 18 + Vite 5

**Primary Dependencies**: zone-middleware-suite **1.0.1**（公开发布线：common/web/security/log/redis/database/http，GitHub Pages Maven 仓 `zone-middleware-releases`）· MyBatis-Plus 3.5.12（database 钉版）· fastjson2（总纲 9.1，禁 jackson）· springdoc 2.8.6 + knife4j（dev 文档）· antd 5 + ECharts（前端）· vitest 2.x + @testing-library/react 16（前端测试）

**Storage**: MySQL 8.4.5 共享实例，库 `zone_llm_gateway`（Flyway V1 基线 + V2；本批新增 **V3**）· Redis 8.8.0 db4（suite 会话令牌/签名 nonce/IP 锁沿用）

**Testing**: JUnit 5 + Mockito + Spring Boot Test（集成测试禁用虚拟线程 + 隔离参数 `-Dgw.it.db-name/-Dgw.it.redis-db`）；前端 `pnpm test`（vitest + jsdom）；`scripts/e2e.sh` 真实链路

**Target Platform**: macOS / Linux server，端口 web 5209 / server 8215（不变，无新监听端口）

**Project Type**: 全栈（DDD 六模块后端 + React SPA 控制台）

**Performance Goals**: 管理面 QPS 低（<50），RBAC 每请求成员+团队直查不加缓存即达标；数据面指标零回归（批 0 基线）

**Constraints**: 数据面 OpenAI 兼容逐字段零变化；管理面全端点 `@ZoneSignCheck` 签名链（web 策略 + nonce + requireLogin）；身份域列表分页完整可浏览（移除 500/200 写死钳制）；全新安装向导闭环 ≤5 分钟；成员停用/密钥停用秒级生效

**Scale/Scope**: 单组织部署（成员/项目不限量）；新增后端 6 表 6 Controller + 前端 4 页面 1 向导；存量数据无损迁移

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

> `.specify/memory/constitution.md` 为未实例化模板——本项目治理约束以总纲（../AGENTS.md）、zone-coding-standards skill 与项目 AGENTS.md 批次规范为准，逐条对照如下：

| 门禁 | 结论 |
|------|------|
| fastjson2 禁 jackson（总纲 9.1） | ✅ PASS — 身份源 REST 用 fastjson2 解析，不引各家 SDK（SDK 传递 jackson，见 research D1） |
| DDD 六模块依赖方向 + ArchUnit 七条 | ✅ PASS — 新实体归 domain/entity、仓储接口 domain/repository、DO/Mapper/Translator 归 infrastructure、应用服务 service.service(+impl)、控制器 web/controller；suite security 依赖已在 infra/web |
| 管理面动作式 POST + ZoneResult + BaseRequest | ✅ PASS — 新端点一律 `POST /xxx/page|create|…`，Req extends BaseRequest + @Valid，出参 Res record |
| Controller 路径版本化 `/api/admin/v1` | ✅ PASS — 复用既有前缀占位符 |
| 签名鉴权链全覆盖（@ZoneSignCheck） | ✅ PASS — 新 Controller 全注解；OAuth 回调经前端中转签名（见 research D2）；`/setup/*`、`/auth/login` 同为"仅签名免登录态"窗口 + 服务端空表守卫 |
| 数据面 `/v1/**` OpenAI 兼容零变化 | ✅ PASS — 本批不改管道/鉴权/错误体；gw_api_key 仅加可空归属列（spec FR-017/SC-008） |
| 端口规则（无新监听端口） | ✅ PASS — 5209/8215 不变；不新增中间件/容器（身份源 HTTP 直连，无 MQ/新存储） |
| 密钥面（不新增根 .env 密钥槽位） | ✅ PASS — 身份源凭据由管理员经控制台录入（AES-GCM 密文复用 LLM_GW_MASTER_KEY，同渠道 ENCRYPTED 模式）；签名 secret 双端下发模型不变 |
| 集成测试隔离 + 禁虚拟线程 | ✅ PASS — 沿用 `-Dgw.it.*` 隔离参数，本批验证错开库/Redis db |

**Phase 1 复检**：设计未引入任何违反项；唯一新增外部交互（三家开放平台 HTTP）不落地新中间件。**GATE 通过。**

## Project Structure

### Documentation (this feature)

```text
specs/003-identity-permission/
├── plan.md              # 本文件
├── research.md          # Phase 0 决策记录
├── data-model.md        # Phase 1 实体与 V3 迁移
├── quickstart.md        # Phase 1 验证指南
├── contracts/
│   ├── admin-api-new.md         # 新增/变更管理面端点契约
│   ├── admin-api-consumed.md    # 存量端点零变化基线 + /auth/me、密钥归属扩展
│   └── frontend.md              # 前端路由/菜单/向导/OAuth 回调契约
└── tasks.md             # Phase 2 (/speckit-tasks，另行生成)
```

### Source Code (repository root)

```text
server/                                  # DDD 六模块（批 1 基线）
├── zone-llm-gateway-domain/
│   └── com/zone/llmgateway/domain/
│       ├── entity/        # + Team, Member, LoginIdentity, IdentitySource, SyncRun（App/ApiKey 加字段）
│       ├── repository/    # + TeamRepository, MemberRepository, LoginIdentityRepository,
│       │                  #   IdentitySourceRepository, SyncRunRepository（AdminUserRepository 退役）
│       ├── gateway/       # + IdentityAuthProvider (SPI：认证+通讯录), SessionTokenGateway（既有，扩展）
│       └── valueobject/   # + AdminSession 扩展 globalRole；+ ActorContext（成员/角色/管理团队）
├── zone-llm-gateway-infrastructure/
│   └── infrastructure/
│       ├── persistence/   # + GwTeamDO/GwMemberDO/… + Mappers + Translators + RepositoryImpl
│       ├── identity/      # + FeishuDirectoryClient, WecomDirectoryClient, DingtalkDirectoryClient
│       │                  #   （IdentityAuthProvider SPI 三实现 + DirectoryRestClient 收口）
│       └── gateway/       # SessionTokenGatewayImpl 载荷扩展
├── zone-llm-gateway-service/
│   └── service/
│       ├── service/       # + MemberAdminService, TeamAdminService, IdentitySourceAdminService,
│       │                  #   PortalAppService, SetupAppService, DirectorySyncService
│       │                  #   （AdminAuthAppService/FirstAdminAppService 改造）
│       ├── request/       # + 对应 Req/Cmd
│       └── response/      # + 对应 Res
├── zone-llm-gateway-web/
│   └── web/
│       ├── controller/    # + SetupController, MemberController, TeamController,
│       │                  #   IdentitySourceController, PortalController（AuthController 扩展）
│       ├── auth/          # + @RequireRole 注解 + RoleCheckInterceptor（全局角色粗粒度强制）
│       └── config/        # GatewayStartupRunner 编排调整（向导接管首管理员）
└── zone-llm-gateway-bootstrap/
    └── resources/db/migration/V3__identity_and_permission.sql

web/                                     # React 控制台
└── src/
    ├── pages/             # + Setup.tsx（向导）, Members.tsx（成员名册+团队）, IdentitySources.tsx,
    │                      #   Portal.tsx（自助门户）, LoginCallback.tsx
    ├── components/        # + members/ 组件族（如需抽离）
    └── api/               # client.ts 扩展（成员/团队/身份源/门户调用）
```

**Structure Decision**: 完全落在批 1 既有 DDD 六模块 + web 前端结构内，不新增顶层模块；身份域按"entity/repository→domain、DO/Mapper/Translator→infrastructure、应用服务→service、Controller/拦截器→web"落位，身份源外部协议适配器独立 `infrastructure/identity` 包（与 gateway 上游适配器同级的传输层适配）。

## Complexity Tracking

> 无门禁违反项，本表留空。
