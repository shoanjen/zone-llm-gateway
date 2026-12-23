-- =====================================================================
-- V5 · 准入与提额审批流（批 3b，specs/005-approval-workflow/data-model.md）
-- 新表 gw_approval_request（单表双类型 + pending_flag 部分唯一防在途重复）
-- gw_app 两审批门槛列（默认 0＝存量即时签发逐字节零变化）
-- 落地后冻结：已应用迁移不可改任何字符（V2 checksum 教训）
-- =====================================================================

CREATE TABLE IF NOT EXISTS gw_approval_request (
  id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
  type                 VARCHAR(24) NOT NULL COMMENT 'KEY_ISSUE 接入 / QUOTA_INCREASE 提额',
  app_id               BIGINT      NOT NULL COMMENT '目标项目（应用）',
  team_id              BIGINT      NOT NULL COMMENT '申请时项目团队快照（审批范围过滤；项目改归属不追改在途单）',
  applicant_member_id  BIGINT      NOT NULL COMMENT '申请成员',
  status               VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED/CANCELLED/EXPIRED',
  payload              JSON        NOT NULL COMMENT '接入=签发参数快照；提额={field,currentValue,desiredValue,reason}',
  field                VARCHAR(24) NULL COMMENT '提额目标字段冗余列（MONTHLY_QUOTA/DAILY_QUOTA/BUDGET）供去重；接入 NULL',
  pending_flag         TINYINT     NULL COMMENT '在途=1，终态=NULL（NULL 不参与唯一冲突→部分唯一）',
  approver_member_id   BIGINT      NULL COMMENT '审批成员（领取/生效归属可查）',
  decided_at           DATETIME    NULL COMMENT '通过/驳回时刻',
  reject_reason        VARCHAR(256) NULL COMMENT '驳回理由（驳回必填）',
  claim_expire_at      DATETIME    NULL COMMENT '接入批准后领取窗口（默认+7天，过期定时判定 EXPIRED）',
  claimed              TINYINT     NOT NULL DEFAULT 0 COMMENT '接入明文是否已领取（领取即签发）',
  created_at           DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_pending (app_id, type, applicant_member_id, pending_flag),
  KEY idx_scope (team_id, status, type),
  KEY idx_applicant (applicant_member_id, status)
) COMMENT '准入/提额申请单（只经状态机流转；批准生效动作幂等靠 CAS）';

ALTER TABLE gw_app
  ADD COLUMN approval_key_issue     TINYINT NOT NULL DEFAULT 0 COMMENT '新密钥签发需审批 1/0（默认关=现状即时签发，批 3b）',
  ADD COLUMN approval_quota_increase TINYINT NOT NULL DEFAULT 0 COMMENT '配额/预算上调需审批 1/0（默认关）';
