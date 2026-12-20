-- =====================================================================
-- V3 · 身份与权限（批 2，specs/003-identity-permission/data-model.md）
-- 新 6 表：team / member / team_member / login_identity / identity_source / sync_run
-- 存量迁移：默认团队种子 → gw_app 回填 team_id → gw_admin_user 行迁移为
--          PLATFORM_ADMIN 成员并入默认团队 → gw_api_key 增成员归属列 → 旧表退役
-- 落地后冻结：已应用迁移不可改任何字符（V2 checksum 教训）
-- =====================================================================

-- 1. 团队（成员与项目的分组单位）
CREATE TABLE IF NOT EXISTS gw_team (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  code        VARCHAR(32)  NOT NULL COMMENT '团队编码（同步团队生成 <source>_<ext> 型）',
  name        VARCHAR(64)  NOT NULL COMMENT '团队名',
  status      TINYINT      NOT NULL DEFAULT 1 COMMENT '1启用 0停用（同步发现部门消失时置 0）',
  source      VARCHAR(16)  NOT NULL DEFAULT 'LOCAL' COMMENT 'LOCAL/FEISHU/WECOM/DINGTALK',
  external_id VARCHAR(64)  NULL COMMENT '外部部门稳定 id（LOCAL 为 NULL）',
  created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_team_code (code),
  UNIQUE KEY uk_team_source_ext (source, external_id)
) COMMENT '团队';

-- 2. 成员（组织内自然人档案；只停用不物理删除，历史可追溯）
CREATE TABLE IF NOT EXISTS gw_member (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  username      VARCHAR(64)  NOT NULL COMMENT '登录账号（外部来源生成 <source>_<ext> 型，外部 id 可达 28+ 字符故放宽到 64）',
  name          VARCHAR(64)  NOT NULL COMMENT '姓名',
  phone         VARCHAR(20)  NULL COMMENT '账号合并识别键（唯一；NULL 不参与冲突）',
  email         VARCHAR(128) NULL COMMENT '账号合并识别键（唯一）',
  password_hash VARCHAR(100) NULL COMMENT 'bcrypt；仅 LOCAL 来源有值',
  global_role   VARCHAR(16)  NOT NULL DEFAULT 'MEMBER' COMMENT 'PLATFORM_ADMIN/MEMBER/READ_ONLY',
  status        TINYINT      NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  source        VARCHAR(16)  NOT NULL DEFAULT 'LOCAL' COMMENT 'LOCAL/FEISHU/WECOM/DINGTALK/SYNC',
  last_login_at DATETIME     NULL COMMENT '最近登录时间',
  created_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_member_username (username),
  UNIQUE KEY uk_member_phone (phone),
  UNIQUE KEY uk_member_email (email)
) COMMENT '成员';

-- 3. 成员-团队关系（一人多团队；团队管理员角色落关系上）
CREATE TABLE IF NOT EXISTS gw_team_member (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  team_id    BIGINT      NOT NULL,
  member_id  BIGINT      NOT NULL,
  team_role  VARCHAR(16) NOT NULL DEFAULT 'MEMBER' COMMENT 'TEAM_ADMIN/MEMBER',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_team_member (team_id, member_id),
  KEY idx_tm_member (member_id)
) COMMENT '成员-团队关系';

-- 4. 登录身份（一人可绑多外部身份；账号合并/解绑的操作对象）
CREATE TABLE IF NOT EXISTS gw_login_identity (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  member_id         BIGINT       NOT NULL,
  source            VARCHAR(16)  NOT NULL COMMENT 'FEISHU/WECOM/DINGTALK（不含 LOCAL）',
  external_id       VARCHAR(64)  NOT NULL COMMENT '外部用户稳定 id',
  external_union_id VARCHAR(64)  NULL COMMENT 'union_id 冗余列（仅展示/排障，不作合并键）',
  display_name      VARCHAR(128) NULL COMMENT '外部侧姓名快照',
  created_at        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_login_identity (source, external_id),
  KEY idx_li_member (member_id)
) COMMENT '登录身份';

-- 5. 身份源配置（凭据 AES-GCM 密文，复用 LLM_GW_MASTER_KEY 机制，同渠道 ENCRYPTED 模式）
CREATE TABLE IF NOT EXISTS gw_identity_source (
  id                    BIGINT AUTO_INCREMENT PRIMARY KEY,
  type                  VARCHAR(16) NOT NULL COMMENT 'FEISHU/WECOM/DINGTALK',
  enabled               TINYINT     NOT NULL DEFAULT 0 COMMENT '1启用 0停用',
  credential_cipher     TEXT        NULL COMMENT 'base64(iv||aes-gcm(json))，JSON 含 appKey/appSecret/corpId/agentId/redirectUri',
  sync_interval_minutes INT         NOT NULL DEFAULT 0 COMMENT '0=不自动同步；>0 固定周期（分钟）',
  last_sync_at          DATETIME    NULL COMMENT '最近同步完成时间',
  updated_at            DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_identity_source_type (type)
) COMMENT '身份源配置';

-- 6. 同步历史（手动/周期同步的报告落库，可审计）
CREATE TABLE IF NOT EXISTS gw_sync_run (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  source_type     VARCHAR(16)  NOT NULL COMMENT 'FEISHU/WECOM/DINGTALK',
  trigger_type    VARCHAR(8)   NOT NULL COMMENT 'MANUAL/SCHEDULED（避开保留字 trigger）',
  status          VARCHAR(8)   NOT NULL COMMENT 'OK/PARTIAL/FAILED',
  dept_added      INT NOT NULL DEFAULT 0 COMMENT '部门新增数',
  dept_disabled   INT NOT NULL DEFAULT 0 COMMENT '部门停用数',
  member_added    INT NOT NULL DEFAULT 0 COMMENT '成员新增数',
  member_updated  INT NOT NULL DEFAULT 0 COMMENT '成员更新数',
  member_disabled INT NOT NULL DEFAULT 0 COMMENT '成员离职停用数',
  keys_disabled   INT NOT NULL DEFAULT 0 COMMENT '离职联动停用密钥数',
  message         VARCHAR(500) NULL COMMENT '失败/摘要',
  started_at      DATETIME NOT NULL COMMENT '开始时间',
  finished_at     DATETIME NULL COMMENT '结束时间',
  KEY idx_sr_source (source_type, started_at)
) COMMENT '通讯录同步历史';

-- 7. 默认团队种子（幂等：code 唯一键兜底）
INSERT INTO gw_team (code, name, status, source)
SELECT 'default', '默认团队', 1, 'LOCAL' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM gw_team WHERE code = 'default');

-- 8. 应用挂团队（存量回填默认团队；新列先加后回填）
ALTER TABLE gw_app
  ADD COLUMN team_id BIGINT NULL COMMENT '归属团队',
  ADD KEY idx_app_team (team_id);

UPDATE gw_app
SET team_id = (SELECT id FROM gw_team WHERE code = 'default')
WHERE team_id IS NULL;

-- 9. 密钥成员归属列（NULL=系统签发/存量手填；存量 owner 文本列原样保留展示）
ALTER TABLE gw_api_key
  ADD COLUMN owner_member_id BIGINT NULL COMMENT '归属成员',
  ADD COLUMN issued_by_member_id BIGINT NULL COMMENT '签发人成员',
  ADD KEY idx_key_owner (owner_member_id);

-- 10. 管理员迁移为成员（凭据/状态原样保留，name 暂以 username 充当，控制台可改）并入默认团队，旧表退役
INSERT INTO gw_member (username, name, password_hash, global_role, status, source)
SELECT username, username, password_hash, 'PLATFORM_ADMIN', status, 'LOCAL'
FROM gw_admin_user;

INSERT INTO gw_team_member (team_id, member_id, team_role)
SELECT (SELECT id FROM gw_team WHERE code = 'default'), id, 'MEMBER'
FROM gw_member;

DROP TABLE gw_admin_user;
