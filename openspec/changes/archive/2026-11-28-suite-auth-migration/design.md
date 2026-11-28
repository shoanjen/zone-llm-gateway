# Design · suite-auth-migration

## Context

现状：自研 JWT（common.util.JwtService，jjwt 0.12.6，HMAC + `GatewayProperties.admin.jwtSecret/jwtTtlHours=2h`），`AdminAuthInterceptor` 解析 `Authorization: Bearer` 并写 `admin.uid`/`admin.username` 请求属性（审计切面 AdminAuditAspect 依赖这两个属性名）；前端 client.ts 存 `gw_token` 于 localStorage。suite security 模块提供 `ZoneTokenService`（issueToken/parseToken/revokeToken/revokeUserTokens，Redis 会话）、`ZoneSecurityContext`、`ZoneAuthTokenResolver`；suite 的 `@ZoneSignCheck` 是签名校验链（Zone-Access-Token 签名 + 时间窗 + 防重放，requireLogin 附加 Zone-Auth-Token 校验），非纯登录鉴权。suite-auth-migration 的动机（Q1）与范围确认见 proposal.md。

## Goals / Non-Goals

**Goals:**

- 登录签发/校验切换 ZoneTokenService（Redis 会话，2h TTL 语义保持）
- 服务端吊销能力落地：登出端点 + 禁用/改密强制下线
- 与 suite 对齐：ZoneSecurityContext 提供登录者信息；自研 JWT/jjwt 退役

**Non-Goals:**

- 不启用 @ZoneSignCheck 签名链（控制台可信前端无需签名；开放 API 场景另行变更——需前端实现签名算法 + sign.secret 分发）
- 不动数据面 Bearer sk-llm-* 密钥鉴权（CredentialGateway 链路）
- 不引入多管理员/RBAC（单管理员模式保持）
- 不做双 token 兼容期（dev 环境一次性切换）

## Decisions

### D1 方案对比：suite ZoneTokenService vs JWT+自建吊销

备选 ②（保留 JWT + Redis 黑名单）被否：吊销/会话治理是重复造轮子，且仍与 suite 割裂。选 ZoneTokenService：`revokeUserTokens` 原生支持强制下线；Redis 会话对管理面单管理员场景成本可忽略（管理面本就依赖 Redis）；`parseToken` 泛型解析避免手工 claims 处理（旧实现经 Number 中转取 uid 的 gson 兼容代码可删）。

### D2 令牌头与属性语义保持

- 请求头：`Zone-Auth-Token: <token>`（suite 契约头；与签名链的 Zone-Access-Token 是两个头，本变更只用前者）
- `AdminAuthInterceptor` 保持注册位置与排除路径（`/auth/login` 白名单 + 新增 `/auth/logout` 走拦截器），解析逻辑换 ZoneTokenService；**`admin.uid`/`admin.username` 请求属性名保持不变**（AdminAuditAspect/MonitorAuth 等下游零改动），同时写 `ZoneSecurityContext`（suite 语义入口，清理责任随拦截器 afterCompletion 交代）
- 前端 localStorage 键名 `gw_token` 保持（存 Zone-Auth-Token 值），避免登录页/拦截器之外的散落改动

### D3 会话 TTL 与吊销策略

TTL 2h 语义保持（suite `zone.middleware.security.*` 配置或 ZoneTokenService 参数，实施时按其配置面落位）；`GatewayProperties.admin.jwtSecret/jwtTtlHours` 退役。吊销触发点：① `POST /auth/logout`（新端点，走拦截器取当前 token 后 revokeToken）；② 管理员禁用/改密场景——当前单管理员无「管理管理员」界面，落地为：登录成功后校验 isActive（既有）+ 预留 revokeUserTokens 调用点（禁用入口若未来出现直接接线），本次实现 logout 与 API 层吊销能力（spec 的禁用 Scenario 以服务能力验收，经 API 直调 revokeUserTokens 演示）。

### D4 登录流程整合

`AdminAuthAppService.login`：锁定检查（LoginGuard 不动）→ BCrypt 校验（不动）→ `ZoneTokenService.issueToken(uid, username)` 替换 `jwtService.issue`；响应体形状保持 `{token, username}`（仅 token 值形态变化，前端无感）。`/auth/me` 从请求属性读取保持。

### D5 前端切换

client.ts：请求头 `cfg.headers['Zone-Auth-Token'] = token`（替换 Authorization Bearer）；401 处理逻辑不变（HTTP 401 分支 + BIZ-4002 分支均保留）。登录页脚注「JWT · 2h · 5 次失败锁定 10min」→「会话令牌 · 2h 可吊销 · 5 次失败锁定 10min」；工作台头部登出按钮接 `POST /auth/logout`（若既有登出仅清 localStorage，则补服务端吊销调用）。

### D6 退役清单

`common.util.JwtService` + `JwtServiceTest` 删除；common pom 移除 jjwt-api/gson/impl 三件；`GatewayProperties.Admin` 两个 jwt 字段删除；`ApiKeyManager` 等其余 common 工具不动。

## Risks / Trade-offs

- [suite token 解析依赖 Redis 可用] → 管理面全部治理功能（限流/配额/配置缓存失效本就依赖 Redis）无新增依赖面；Redis 故障时管理面本已不可用
- [suite token 配置面与既有 properties 落点差异] → 实施首日按二方包手册 §9/配置表核对配置键（token TTL、header 名可配置性），有偏差在本变更 design 附录记录
- [审计切面依赖请求属性] → 属性名保持（D2），审计回归用例覆盖
- [单管理员禁用无界面入口，强制下线 Scenario 验收路径] → 经服务 API 直调 revokeUserTokens 演示 + logout 场景主验收
- [前端 token 头切换遗漏散落调用] → grep `Authorization`/`gw_token` 全站核对；接口测试脚本（如有）同步

## Migration Plan

1. suite security 装配核对（Bean/配置键/Redis 键空间）+ 登录签发切换（前端同批切头）
2. 拦截器切换 + 登出端点 + 吊销能力
3. 退役 JwtService/jjwt/配置字段
4. 回归：登录/锁定/登出吊销/强制下线 + 10 页冒烟 + 审计切面回归
5. 回滚：还原登录与拦截器两个文件 + pom（无数据迁移，回滚零成本）

## Open Questions

（无——非目标边界（签名链）、头名、TTL、属性语义均已定；suite 配置键具体名以实施首日核对为准，不影响方案与任务拆分。）
