# Proposal · suite-auth-migration

## Why

管理面认证现为自研 JWT（jjwt）：无状态不可吊销（管理员改密/禁用后旧 token 仍有效至 2h TTL 自然过期，服务端无法强制下线）、无会话视角（无法审计在线状态）、与 suite 安全体系割裂。zone-middleware-security 提供 `ZoneTokenService`（issueToken/parseToken/revokeUserTokens，Redis 会话存储）与 `ZoneSecurityContext`——对齐后获得：服务端即时强制下线（登出/禁用/改密吊销）、会话治理能力，并为未来开放 API 叠加 `@ZoneSignCheck` 签名链打底（explore 会话 2026-11-23 确认，Q1）。

## What Changes

- **BREAKING**：登录签发从自研 JWT（响应 `Authorization: Bearer eyJ…`）切换 suite `Zone-Auth-Token`（ZoneTokenService 签发，Redis 会话，默认 2h TTL 语义保持）
- 请求头切换：管理端点鉴权头从 `Authorization: Bearer` 切 `Zone-Auth-Token`；`AdminAuthInterceptor` 改经 ZoneTokenService 解析登录态并写入 `ZoneSecurityContext`（`admin.uid`/`admin.username` 请求属性语义保持——审计切面依赖）
- 会话治理：新增 `POST /auth/logout`（吊销当前 token）；管理员禁用/改密 → `revokeUserTokens` 即时强制下线
- 退役自研 `JwtService`（common.util）与 jjwt 三件依赖
- 防暴力锁定语义保持（5 次失败锁 10min，LoginGuard 不动）；`/auth/me` 行为保持
- **非目标**：`@ZoneSignCheck` 签名链（Zone-Access-Token 签名/时间窗/防重放）——控制台为可信前端，签名链属开放 API 场景另行变更；数据面 Bearer sk-llm-* 密钥鉴权完全不动
- 前端 `client.ts` 头切换 + 登录页脚注文案（「JWT · 2h」→「会话令牌 · 2h · 可吊销」）

### 不变项

- 登录校验规则（BCrypt 匹配、isActive 校验）、锁定策略、返回体外壳（ZoneResult + BIZ-4002/BIZ-4003）、管理面协议（admin-api-post-protocol 交付后的形态）、数据面协议

## Capabilities

### New Capabilities

（无）

### Modified Capabilities

- `admin-api`: 「管理面认证」Requirement MODIFIED——签发载体 JWT → Zone-Auth-Token（suite ZoneTokenService/Redis 会话），新增服务端吊销语义（登出/禁用即时下线）；锁定与访问控制语义保持。

## Impact

- 后端：`AuthController`（登录/登出/me）、`AdminAuthInterceptor`、`AdminAuthAppService`（签发切换）；退役 `common.util.JwtService` + jjwt 依赖（common pom）；`GatewayProperties.admin.jwtSecret/jwtTtlHours` 配置项退役（TTL 语义迁 suite 配置）
- 前端：`client.ts` 请求头与 localStorage 键语义（存 Zone-Auth-Token 值）、登录页脚注
- 测试：`JwtServiceTest` 退役；登录/锁定用例改为 token 断言；新增吊销场景
- 规格：admin-api「管理面认证」MODIFIED（既有 Scenario「登录与访问控制」「暴力破解锁定」语义保持，token 形态切换）
- 运维：Redis 新增会话键空间（suite 管理，`spring.data.redis.database=4` 同库）
