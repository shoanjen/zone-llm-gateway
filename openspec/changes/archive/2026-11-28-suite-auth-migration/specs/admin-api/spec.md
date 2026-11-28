# Spec Delta · admin-api

## MODIFIED Requirements

### Requirement: 管理面认证

管理面 SHALL 提供 `POST /api/admin/auth/login`（用户名+密码），经二方包 `ZoneTokenService` 签发会话令牌 `Zone-Auth-Token`（Redis 存储，默认 2 小时过期），全部管理端点 MUST 校验该令牌（请求头 `Zone-Auth-Token`），缺失/无效/过期返回 401（ZoneResult `BIZ-4002`）。连续 5 次登录失败 SHALL 锁定该来源 10 分钟（既有语义保持）。登录态 SHALL 服务端可吊销：`POST /auth/logout` SHALL 吊销当前令牌；管理员被禁用或口令变更后其全部在线会话 SHALL 即时强制下线（revokeUserTokens）。自研 JWT SHALL 退役，不再作为管理面凭证。当前登录者信息 SHALL 经 `ZoneSecurityContext` 提供（uid/username 语义与既有审计/接口一致）。

#### Scenario: 登录与访问控制

- **WHEN** 正确凭据登录后携带 Zone-Auth-Token 调用任意管理端点
- **THEN** 正常放行；未携带、携带过期或已被吊销的令牌时返回 401

#### Scenario: 暴力破解锁定

- **WHEN** 同一来源连续 5 次登录失败
- **THEN** 10 分钟内即使密码正确也拒绝登录并提示锁定剩余时间（语义与切换前一致）

#### Scenario: 登出即时吊销

- **WHEN** 已登录管理员调用 `POST /auth/logout` 后再以原令牌访问任意管理端点
- **THEN** 原令牌立即失效（401），无需等待 TTL 过期

#### Scenario: 禁用强制下线

- **WHEN** 管理员处于在线会话期间被禁用（或口令变更）
- **THEN** 其全部在线令牌被服务端吊销，后续请求立即 401（强制下线）
