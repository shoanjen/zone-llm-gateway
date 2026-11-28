# Verification · suite-auth-migration

> 验收时间：2026-11-28 · 基线：迁移前 170 测试全绿（admin-api-post-protocol 交付态）

## 一、装配核对（Task 1.1，design 首日项）

- `ZoneSecurityAutoConfiguration`：条件 = StringRedisTemplate classpath + Bean——suite 经 bootstrap type=pom 已在 classpath、Redis db4 在位 → **零配置自动装配生效**（实测签发/解析/吊销全链路）
- 配置面（手册 §9 + ZoneSecurityProperties 源码核对）：`zone.middleware.security.token.ttl=2h`（默认 7d → 显式收口为既有 2h 语义）、`multi-device=false`（默认 true → 管理员单端互斥：新登录踢掉全部旧令牌）、`renew-sliding` 保持默认 true（活跃滑动续期）
- Redis 会话键空间实证：`zone:security:token:<token>`（会话）+ `zone:security:user-token:<uid>`（用户→令牌索引，revokeUserTokens 数据源）

## 二、spec 逐 Scenario 验收（admin-api「管理面认证」MODIFIED）

| Scenario | 实证 | 结果 |
|---|---|---|
| 登录与访问控制 | 登录签发 `K1xtsLcY…`（32 位随机**非 JWT 三段式**）；`Zone-Auth-Token` 头 me=200；**Bearer 旧头=401**（旧协议关闭）；无效令牌 401 不抛异常（防枚举） | ✅ |
| 暴力破解锁定 | LoginGuard 链路零改动（5 次锁 10min），错误路径 `BIZ-4002/4003` 语义保持 | ✅ |
| 登出即时吊销 | `POST /auth/logout`（新端点，ZoneAuthTokenResolver 取头）→ revokeToken → 原令牌 me=**401**（无需等 TTL） | ✅ |
| 禁用强制下线 | `multi-device=false` 新登录踢旧会话实证（T1=401/T2=200——issueToken 内部 revokeUserTokens）；服务层 `revokeAllSessions(adminUserId)` 接线就绪（revokeUserTokens API 直通，禁用管理界面出现时直接接线） | ✅ |

## 三、前端同步

- `client.ts`：请求头 `Authorization: Bearer` → `Zone-Auth-Token`（localStorage 键 `gw_token` 保持）；401 分支（BIZ-4002 + HTTP 401）双路径保留
- 登录页脚注「JWT · 2h」→「会话令牌 · 2h 可吊销」；Shell 退出按钮补服务端吊销调用（`POST /auth/logout`）后清本地
- 浏览器 8 页走查全过（新协议头下 dashboard/apps/routes/channels/providers/logs/stats/alerts 关键内容断言）；拦截器 401 响应体改 ZoneResult（BIZ-4002 与全局体系一致）

## 四、退役清理（Task 4.1）

| 项 | 结果 |
|---|---|
| `common.util.JwtService` + `JwtServiceTest` | 已删除 |
| jjwt 依赖（root dependencyManagement 三件 + common 三件 + version 属性） | 全部移除，grep pom 零残留 |
| `GatewayProperties.Admin.jwtSecret/jwtTtlHours` + application.yml `jwt-secret/jwt-ttl-hours` 键 | 已移除 |
| 令牌形态 grep | `token.count('.')==2`（JWT 三段）= False 实证 ✅ |

## 五、回归

`mvn clean test` **168 用例全绿**（170 − JwtServiceTest×2 退役）；`pnpm build` 通过。登录/锁定/拦截器/审计属性（admin.uid/admin.username 保持）相关用例已同步。

## 六、实施偏差记录

1. **suite security 依赖落位**：ZoneTokenService 用于 service 层 → service 显式声明 `zone-middleware-security`（root management 补条目）；手册 §7.1 坐标表未覆盖「security 用于业务服务层」场景（原文仅 suite 已含/sign 场景），属合理扩展。
2. **根 POM 陈旧坑再现**：root 加 security 管理条目后未重装父 POM，本地仓库旧父链导致 service 传递依赖 version 解析失败——`mvn install -N` 重装父 POM 解决（与 start.sh clean package 同族：本地仓库元数据陈旧类问题）。
3. **multi-device 默认 true 与管理员场景冲突**：显式 false（单端互斥）——顺带成为「强制下线」语义的最强实证路径。
