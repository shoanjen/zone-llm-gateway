# Phase 1 Contracts: 批 2 新增/变更管理面接口

> 通用约定（全部端点适用，不再逐条重复）：
> - 前缀 `/api/admin/v1`（`${llm-gateway.admin.path-prefix}`）；统一返回体 `ZoneResult<T>`（success/code/message/data）；
> - 动作式 POST 协议：读= `POST /xxx/page` 等，写= `POST /xxx/create|update|…`；无 GET+PUT/DELETE；
> - Req extends `BaseRequest`（stamp 字段 reqId/timestamp/platform 由前端 sign.ts 注入顶层）；@Valid 字段级校验 → BIZ-4001；
> - `@ZoneSignCheck` 全端点；除「登录/向导/公开信息」三类（类级仅签名）外一律 `requireLogin = true`；
> - 出参一律 Res record（@Schema 中文描述）；错误码遵循 docs/错误码登记.md（BIZ-4001/4002/4003/4004/4005 复用，新码落 BIZ-7xxx 段并登记）；
> - 每个方法 javadoc（功能句 + @param/@return/@throws，@throws 只写实证定码）。

## 1. 初始化向导（Setup）— `SetupController`

> 类级 `@ZoneSignCheck`（仅签名免登录态）。**零成员守卫**：全部写端点前置"成员表为空"，非空一律 BIZ-4003（research D11）。

| 端点 | Req | Res | 说明 |
|------|-----|-----|------|
| GET `/setup/status` | — | `{ initialized: boolean, identitySourcesEnabled: string[] }` | 前端首屏判定是否进向导；initialized = 成员表非空 |
| POST `/setup/admin` | `{ username, password, name }` | `LoginRes`（同 /auth/login 出参，向导完成即登录） | 创建第一个超级管理员（global_role=PLATFORM_ADMIN, source=LOCAL）+ 默认团队 + 团队成员关系；username ≤32、密码 8–72 字节（BIZ-4001） |
| POST `/setup/identity-source` | `{ type, credential{...}, redirectUri? }` | `{ id, type, enabled: true }` | 向导第二步：配置并启用一个外部身份源（可选步骤）；连通性测试失败返回 BIZ-7004（身份源不可用），可强制跳过 `{skipTest:true}` |

## 2. 认证（Auth）— `AuthController`（扩展）

| 端点 | Req | Res | 变化 |
|------|-----|-----|------|
| POST `/auth/login` | `{ username, password }` | `{ token, username }` | 形状不变；校验对象从 gw_admin_user 改为 gw_member（LOCAL 来源 + BCrypt + IP 锁不变）；停用成员 → BIZ-4002「账号已停用」 |
| POST `/auth/oauth/login` | `{ source, code }` | `LoginRes` | **新增**（类级仅签名免登录态）：外部身份源 code 换登录（research D2/D9）；source 未启用/凭据未配 → BIZ-7004；识别键冲突无法自动合并 → BIZ-4005（文案含管理员裁决提示） |
| GET `/auth/identity-sources` | — | `[{ type, enabled }]` | **新增**（仅签名免登录态）：登录页渲染身份源按钮（只列 enabled=true 且凭据可用的源） |
| POST `/auth/logout` | — | `{ revokedAt }` | 不变 |
| GET `/auth/me` | — | `AdminMeRes` | **扩展**：`{ uid, username, name, globalRole, teams: [{ teamId, teamName, teamRole }] }`（存量 uid/username 字段保留原形，前端增量消费） |

## 3. 成员名册（Members）— `MemberController`（requireLogin）

| 端点 | Req | Res | 说明 |
|------|-----|-----|------|
| POST `/members/page` | `{ page, size, keyword?, status?, teamId? }` | `{ total, records: MemberRes[] }` | keyword 模糊命中 username/name/phone/email；MemberRes = `{ id, username, name, phone?, email?, globalRole, status, source, teams[], lastLoginAt?, keyCount? }` |
| POST `/members/detail` | `{ id }` | `MemberDetailRes`（含 loginIdentities[]） | 团队管理员可查本团队成员 |
| POST `/members/create` | `{ username, name, password, phone?, email?, globalRole?, teamIds[] }` | `MemberRes` | 平台管理员 |
| POST `/members/update` | `{ id, name?, phone?, email?, globalRole? }` | `MemberRes` | 最后管理员守卫（FR-010）→ BIZ-4005 |
| POST `/members/status` | `{ id, status }` | `MemberRes` | 停用级联停密钥+吊销会话（FR-008）；启用不恢复密钥 |
| POST `/members/teams` | `{ id, memberships: [{ teamId, teamRole }] }` | `MemberRes` | 全量重设团队归属与团队内角色（一人多团队，FR-004） |
| POST `/members/transfer-keys` | `{ fromMemberId, toMemberId }` | `{ transferred: int }` | 密钥批量移交（FR-009）；历史用量不迁移 |
| POST `/members/reset-password` | `{ id, newPassword? }` | `{ id }` | 平台管理员重置；密码入参缺省则生成随机口令（一次性展示）；重置后吊销该成员全部会话 |
| POST `/members/identities/bind` | `{ memberId, source, externalId? }` | `MemberRes` | 手动绑定登录身份（externalId 缺省=按 phone/email 匹配，多命中 BIZ-4005） |
| POST `/members/identities/unbind` | `{ memberId, identityId }` | `MemberRes` | 解绑（FR-033） |
| POST `/members/change-password` | `{ oldPassword, newPassword }` | `{ id }` | 本人改密（普通成员可用）；改后吊销本人其他会话 |

## 4. 团队（Teams）— `TeamController`（requireLogin）

| 端点 | Req | Res | 说明 |
|------|-----|-----|------|
| POST `/teams/page` | `{ page, size, keyword?, status? }` | `{ total, records: TeamRes[] }` | TeamRes = `{ id, code, name, status, source, memberCount, projectCount }` |
| POST `/teams/create` | `{ code, name }` | `TeamRes` | code 唯一（BIZ-4005） |
| POST `/teams/update` | `{ id, name?, status? }` | `TeamRes` | 同步团队改名会被下次同步覆盖（FR-031，文案提示） |
| POST `/teams/delete` | `{ id }` | `DeletedRes` | 有项目或成员 → BIZ-4005（FR-006）；默认团队不可删 |
| POST `/teams/set-member-role` | `{ teamId, memberId, teamRole }` | `TeamRes` | 团队管理员可对本团队执行 |

## 5. 身份源（IdentitySources）— `IdentitySourceController`（requireLogin，平台管理员专属）

| 端点 | Req | Res | 说明 |
|------|-----|-----|------|
| POST `/identity-sources/page` | `{ page, size }` | `{ total, records: IdentitySourceRes[] }` | Res：`{ id, type, enabled, configured, credentialMasked, syncIntervalMinutes, lastSyncAt?, lastSyncStatus? }`（凭据只出掩码） |
| POST `/identity-sources/save` | `{ type, credential?, redirectUri?, syncIntervalMinutes? }` | `IdentitySourceRes` | upsert；credential 传空保持现值；保存后连通性测试 → 失败 BIZ-7004（可 skipTest） |
| POST `/identity-sources/status` | `{ type, enabled }` | `IdentitySourceRes` | 启停即时生效（FR-019） |
| POST `/identity-sources/test` | `{ type }` | `{ ok, message }` | 连通性/凭据探测 |
| POST `/identity-sources/sync` | `{ type }` | `SyncRunRes` | 手动触发全量同步（FR-030），同步完成返回报告 |
| POST `/identity-sources/sync-runs/page` | `{ page, size, type? }` | `{ total, records: SyncRunRes[] }` | 同步历史（自动同步的报告入口） |

## 6. 自助门户（Portal）— `PortalController`（requireLogin；范围=本人/本团队）

| 端点 | Req | Res | 说明 |
|------|-----|-----|------|
| POST `/portal/overview` | `{}` | `{ keys, dayTokens, monthTokens, dayCost, quotaUsage[], projects[] }` | 本人/本团队聚合概览（FR-025） |
| POST `/portal/keys/page` | `{ page, size, keyword?, projectId? }` | `{ total, records: ApiKeyRes[] }` | 仅本人归属或本人可管理团队项目的密钥 |
| POST `/portal/keys/issue` | `{ projectId, name, ownerMemberId? }` | `{ plaintext }` | projectId 必须属于本人所属团队（FR-023/024）→ 否则 BIZ-4003；明文一次性 |
| POST `/portal/keys/status` | `{ keyId, status }` | `ApiKeyRes` | 仅本人密钥或本团队项目密钥（团队管理员） |
| POST `/portal/keys/delete` | `{ id }` | `DeletedRes` | 同上范围校验 |
| POST `/portal/models` | `{}` | `[{ alias, name?, capabilities[], contextLength?, status }]` | 当前可调用别名目录（与 /v1/models 数据源一致，FR-026） |
| GET `/portal/projects` | — | `[{ id, name, teamName }]` | 本人所属团队下的项目（建钥选择器数据源；GET 免登录态不需要——requireLogin 正常） |
| GET `/portal/code-samples`（`?projectId=` POJO 绑定） | — | `Record<lang, code>` | 复用 codegen 链路，范围校验同上 |

## 7. 新错误码登记（BIZ-7xxx 段，交付时同步 docs/错误码登记.md）

| 码 | 枚举 | 场景 |
|-----|------|------|
| BIZ-7004 | IDENTITY_SOURCE_UNAVAILABLE | 身份源未配置/凭据无效/连通失败（登录、保存、同步） |
| BIZ-7005 | LAST_PLATFORM_ADMIN | 最后一个平台管理员不可停用/降级 |
| BIZ-7006 | IDENTITY_MERGE_CONFLICT | 账号合并识别键冲突，需管理员裁决（外部登录被拒） |
| BIZ-7007 | SETUP_NOT_AVAILABLE | 成员表非空后调用 setup 写端点（窗口已关闭） |

## 8. 明确不做（边界）

- 数据面 `/v1/**` 零新增零变更（Bearer 契约、错误体、响应头全不动）；
- 存量 `/apps/**`、`/channels/**`、`/routes/**`、`/stats/**` 等路径与形状不变；仅 AppRes 增量 `teamId/teamName`、ApiKeyRes 增量 `ownerMemberId/ownerDisplay/issuedBy`（向后兼容新增字段）；
- 管理操作审计存储与审计页不在本批（批 4）。
