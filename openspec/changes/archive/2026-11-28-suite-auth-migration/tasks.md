# Tasks · suite-auth-migration

> BREAKING（登录协议）：前端切换与后端小节同批交付。每小节 `mvn test` 全绿再前进；建议在 admin-api-post-protocol 之后实施（Req 契约就位，未来签名链有稳定可签对象）。

## 1. suite security 装配核对（首日）

- [x] 1.1 核对 ZoneTokenService Bean 装配条件与配置键（TTL/header 名/Redis 键空间，二方包手册 §9 + 配置表），所需配置落 bootstrap `application-dev.yml`（2h TTL）；验证上下文启动含 zone security 装配日志/Bean 存在

## 2. 登录签发切换（后端+前端同批）

- [x] 2.1 `AdminAuthAppService.login`：`jwtService.issue` → `ZoneTokenService.issueToken(uid, username)`；响应体形状 `{token, username}` 保持；登录用例断言改 token 形态（非 JWT 三段式）；`mvn test` 绿
- [x] 2.2 前端 `client.ts`：请求头 `Authorization: Bearer` → `Zone-Auth-Token`；登录页脚注文案更新；登录页走查（登录成功进 dashboard）

## 3. 拦截器切换与吊销能力

- [x] 3.1 `AdminAuthInterceptor`：解析改 ZoneTokenService（`Zone-Auth-Token` 头），写 `admin.uid`/`admin.username` 属性（名称保持）+ `ZoneSecurityContext`；afterCompletion 清理上下文；全管理端点 401/放行回归（含 Playwright 10 页冒烟）
- [x] 3.2 新增 `POST /auth/logout`：取当前令牌 revokeToken；前端登出按钮补服务端调用（清 localStorage 保持）；用例：登出后原令牌 401（spec「登出即时吊销」场景）
- [x] 3.3 强制下线能力：服务层暴露 disable 场景的 `revokeUserTokens` 接线（预留入口）+ API 直调演示用例（spec「禁用强制下线」场景）；LoginGuard 锁定用例回归（5 次锁 10min 不变）

## 4. 退役清理

- [x] 4.1 删除 `common.util.JwtService` + `JwtServiceTest`；common pom 移除 jjwt-api/gson/impl；`GatewayProperties.Admin` 移除 jwtSecret/jwtTtlHours；`application*.yml` 对应键清理；验证 grep `jwt|JwtService|jjwt` 主代码零命中（错误码登记/文档历史记述除外）
- [x] 4.2 `mvn clean test` 全绿（受影响用例已同步：登录断言/拦截器路径/审计切面属性回归）

## 5. 验收

- [x] 5.1 spec 逐 Scenario 验收记录 verification.md（登录访问控制/暴力锁定/登出吊销/禁用强制下线四场景）
- [x] 5.2 浏览器走查：登录→10 页→登出→再访问 401→回登录页全链路；审计日志（gw_audit_log）操作者字段正常
- [x] 5.3 文档回填：AGENTS.md 存根鉴权行、错误码登记不变确认、memory 更新（三变更包状态）

## Workflow follow-up（归档阶段）

- /openspec-verify-change 复核 → /openspec-archive-change（admin-api「管理面认证」MODIFIED sync 落主 spec）
- 开放 API 签名链（@ZoneSignCheck + Zone-Access-Token）作为后续独立变更，本变更不预埋实现
