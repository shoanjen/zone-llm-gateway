# Phase 1 Data Model: 身份与权限（批 2）

> 落位：实体 `domain/entity`、仓储接口 `domain/repository`、DO `infrastructure/persistence/dataobject`（Gw 前缀 + DO 后缀）、Translator `persistence/translator`、迁移 `bootstrap/src/main/resources/db/migration/V3__identity_and_permission.sql`。命名遵守 ArchUnit 规则 7（Gw*DO）。

## 实体总览

```text
Member ──< TeamMember >── Team ──< App(项目) ──< ApiKey
   │                                            │
   └──< LoginIdentity >── IdentitySource        └── issued_by_member_id（签发人）
                 (登录身份，一人多条)
IdentitySource ──< SyncRun（同步历史）
```

## 新实体

### Member（成员）— 表 `gw_member`

| 字段 | 类型 | 约束 | 说明 |
|------|------|------|------|
| id | BIGINT AI | PK | |
| username | VARCHAR(64) | UNIQUE uk_member_username | 登录账号（本地登录用；外部登录成员生成 `<source>_<ext>` 型账号，外部 id 可达 28+ 字符故放宽到 64，较初稿 32 为实现期勘误） |
| name | VARCHAR(64) | NOT NULL | 姓名 |
| phone | VARCHAR(20) | NULL, UNIQUE uk_member_phone | 账号合并识别键（FR-007；NULL 不参与唯一约束冲突） |
| email | VARCHAR(128) | NULL, UNIQUE uk_member_email | 账号合并识别键 |
| password_hash | VARCHAR(100) | NULL | bcrypt；仅 LOCAL 来源有值（外部成员可后续设置，走重置） |
| global_role | VARCHAR(16) | NOT NULL, DEFAULT 'MEMBER' | `PLATFORM_ADMIN / MEMBER / READ_ONLY` |
| status | TINYINT | NOT NULL DEFAULT 1 | 1 启用 0 停用（只停用不物理删除，FR-011） |
| source | VARCHAR(16) | NOT NULL DEFAULT 'LOCAL' | `LOCAL / FEISHU / WECOM / DINGTALK / SYNC`（SYNC=同步新建的成员） |
| last_login_at | DATETIME | NULL | |
| created_at / updated_at | DATETIME | NOT NULL | 默认 CURRENT_TIMESTAMP / ON UPDATE |

**不变式（校验规则，service 层执行）**：
- 手机号/邮箱唯一（FR-007；冲突 → BIZ-4005）；
- 最后一个启用中的 PLATFORM_ADMIN 不可停用/降级（FR-010 → BIZ-4005）；
- 停用成员：级联停用其名下全部密钥（owner_member_id 关联）+ 吊销会话（`SessionTokenGateway.revokeAllForUser`）（FR-008）；
- 启用成员不自动恢复密钥（FR-008）；
- source=LOCAL 必有 password_hash；外部成员首次可无。

**状态迁移**：`启用 ⇄ 停用`（无删除）；`global_role` 仅 PLATFORM_ADMIN 可改且受"最后一个管理员"守卫。

### Team（团队）— 表 `gw_team`

| 字段 | 类型 | 约束 | 说明 |
|------|------|------|------|
| id | BIGINT AI | PK | |
| code | VARCHAR(32) | UNIQUE uk_team_code | 编码（同步团队生成 `feishu_<ext>` 型） |
| name | VARCHAR(64) | NOT NULL | |
| status | TINYINT | NOT NULL DEFAULT 1 | 1 启用 0 停用（同步发现部门消失时置 0） |
| source | VARCHAR(16) | NOT NULL DEFAULT 'LOCAL' | 同 gw_member.source |
| external_id | VARCHAR(64) | NULL | 外部部门稳定 id；`uk_team_source_ext(source, external_id)` 幂等 upsert 键 |
| created_at / updated_at | DATETIME | NOT NULL | |

**不变式**：仍有项目（gw_app.team_id 引用）或成员（gw_team_member 引用）时不可删除（FR-006 → BIZ-4005）。

### TeamMember（成员-团队关系）— 表 `gw_team_member`

| 字段 | 类型 | 约束 | 说明 |
|------|------|------|------|
| id | BIGINT AI | PK | |
| team_id | BIGINT | NOT NULL, `uk_team_member(team_id, member_id)` | |
| member_id | BIGINT | NOT NULL | |
| team_role | VARCHAR(16) | NOT NULL DEFAULT 'MEMBER' | `TEAM_ADMIN / MEMBER` |
| created_at | DATETIME | NOT NULL | |

### LoginIdentity（登录身份）— 表 `gw_login_identity`

| 字段 | 类型 | 约束 | 说明 |
|------|------|------|------|
| id | BIGINT AI | PK | |
| member_id | BIGINT | NOT NULL, KEY idx_member | |
| source | VARCHAR(16) | NOT NULL | 外部身份源类型（不含 LOCAL） |
| external_id | VARCHAR(64) | NOT NULL | 外部用户稳定 id；`uk_login_identity(source, external_id)` |
| external_union_id | VARCHAR(64) | NULL | union_id 冗余列（仅展示/排障，不作合并键，D9） |
| display_name | VARCHAR(128) | NULL | 外部侧姓名快照 |
| created_at | DATETIME | NOT NULL | |

### IdentitySource（身份源配置）— 表 `gw_identity_source`

| 字段 | 类型 | 约束 | 说明 |
|------|------|------|------|
| id | BIGINT AI | PK | |
| type | VARCHAR(16) | UNIQUE uk_identity_source_type | `FEISHU / WECOM / DINGTALK` |
| enabled | TINYINT | NOT NULL DEFAULT 0 | |
| credential_cipher | TEXT | NULL | AES-GCM(iv\|\|cipher) base64，载荷 `{appKey, appSecret, corpId?, agentId?, redirectUri?}`（复用 LLM_GW_MASTER_KEY，同渠道 ENCRYPTED 模式） |
| sync_interval_minutes | INT | NOT NULL DEFAULT 0 | 0=不自动同步；>0 为固定周期 |
| last_sync_at | DATETIME | NULL | |
| updated_at | DATETIME | NOT NULL | |

**不变式**：凭据缺失/解密失败/测试连通失败 → 该源标记不可用（登录页不展示、同步失败报告），不影响其余源（FR-021/FR-022）；LOCAL 恒可用，不落本表。

### SyncRun（同步历史）— 表 `gw_sync_run`

| 字段 | 类型 | 约束 | 说明 |
|------|------|------|------|
| id | BIGINT AI | PK | |
| source_type | VARCHAR(16) | NOT NULL | |
| trigger_type | VARCHAR(8) | NOT NULL | `MANUAL / SCHEDULED`（初稿 `trigger` 撞 MySQL 保留字，实现期勘误） |
| status | VARCHAR(8) | NOT NULL | `OK / PARTIAL / FAILED` |
| dept_added / dept_disabled | INT | NOT NULL DEFAULT 0 | |
| member_added / member_updated / member_disabled | INT | NOT NULL DEFAULT 0 | |
| keys_disabled | INT | NOT NULL DEFAULT 0 | 离职联动停用的密钥数 |
| message | VARCHAR(500) | NULL | 失败/摘要 |
| started_at / finished_at | DATETIME | NOT NULL | |

## 既有实体扩展

### App（项目）— 表 `gw_app` 加列

| 新增列 | 类型 | 说明 |
|--------|------|------|
| team_id | BIGINT NULL, KEY idx_app_team | 归属团队；V3 回填默认团队 id（NOT NULL 语义由迁移保证，列保持 NULL 兼容以允许先建团队后建项目的顺序） |

其余列、`uk_app_code`、REST 契约不变（research D4）。`/apps/*` 出参增加 `teamId/teamName`（增量字段，前端向后兼容消费）。

### ApiKey — 表 `gw_api_key` 加列

| 新增列 | 类型 | 说明 |
|--------|------|------|
| owner_member_id | BIGINT NULL, KEY idx_key_owner | 归属成员（NULL=系统签发/存量手填） |
| issued_by_member_id | BIGINT NULL | 签发人成员 id |

- 展示语义：`ownerDisplay = owner_member_id ? member.name : owner(存量文本)`；`created_by` 列保留存量值不动。
- 新签发（管理面/门户）强制落两列；`/keys/owner` 语义升级为成员移交（FR-009）。
- `created_by` 写入从写死 `admin` 改为当前操作成员 username（FR-016）。

### AdminSession（domain valueobject，session 载荷镜像）

```java
record AdminSession(String userId, String username, String globalRole)
```
- 字段名延续 suite rawJson 约定（userId/username 不可改名）；新增 `globalRole` 组件——`SessionTokenGatewayImpl` 载荷同步增加该键，suite 侧多余字段忽略（fastjson2），存量会话（无 globalRole 键）解析为 null → `RoleCheckInterceptor` 兜底查库（升级不踢线）。

### 退役

- `gw_admin_user` 表、`AdminUser` 实体、`AdminUserRepository`、`GwAdminUserDO/Mapper/Translator`：V3 迁移后删除（research D3）。登录链改读 MemberRepository。

## Flyway V3 迁移清单（顺序即执行顺序）

1. `CREATE TABLE gw_team / gw_member / gw_team_member / gw_login_identity / gw_identity_source / gw_sync_run`（含全部唯一键与索引）；
2. 默认团队种子：`INSERT gw_team(code='default', name='默认团队', source='LOCAL')`（幂等：code 唯一）；
3. `UPDATE gw_app SET team_id = (SELECT id FROM gw_team WHERE code='default')`（存量项目回填）；
4. `INSERT gw_member(username,name,password_hash,global_role,status,source) SELECT username, username, password_hash, 'PLATFORM_ADMIN', status, 'LOCAL' FROM gw_admin_user`（name 暂以 username 充当，控制台可改）；
5. `INSERT gw_team_member(team_id, member_id, team_role) SELECT default团队id, id, 'MEMBER' FROM gw_member`；
6. `ALTER TABLE gw_app ADD COLUMN team_id`、`ALTER TABLE gw_api_key ADD COLUMN owner_member_id/issued_by_member_id`（顺序在 2/4 之后回填）；
7. `DROP TABLE gw_admin_user`。

> 注意：V2 教训——已应用迁移不可改注释/内容；V3 为新增文件，落地后冻结。

## 关键查询路径（分页与拼装）

- 团队/项目/成员/密钥四列表：服务端分页（MyBatis-Plus Page），size 钳制统一 `Math.min(size, 1000)`（research D10）；
- 密钥/项目行内名称拼装（团队名/成员名/默认路由名）：页内 `selectBatchIds` 批量取，无全表拉取；
- RBAC 每请求：`MemberRepository.requireById(session.userId)` + `TeamMemberRepository.listByMember(id)`（两条索引查询）；
- 外部登录链：`LoginIdentityRepository.find(source, externalId)` → 未命中 `MemberRepository.findByPhoneOrEmail(phone, email)`（唯一命中才自动绑定）；
- 停用成员级联：`ApiKeyRepository.disableAllOfMember(memberId)` 批量 UPDATE + `sessionTokenGateway.revokeAllForUser(userId)`；
- 最后管理员守卫：`MemberRepository.countEnabledPlatformAdmins()`；
- 离职判定：本 source 全部登录身份 vs 本次拉取集合，差集成员停用。
