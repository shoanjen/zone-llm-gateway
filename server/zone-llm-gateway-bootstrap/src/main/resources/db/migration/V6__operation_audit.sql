-- =====================================================================
-- V6 · 管理操作审计（批 4，specs/006-operation-audit/data-model.md §1）
-- 新表 gw_admin_audit（只增台账：无应用层 UPDATE/DELETE 路径；
--   唯一删除入口=保留期 Job 批删 created_at < now-retentionDays）
-- DATETIME(3) 库时间为准（时钟回拨免疫）；四索引按查询维度
-- 落地后冻结：已应用迁移不可改任何字符（V2 checksum 教训）
-- =====================================================================

CREATE TABLE IF NOT EXISTS gw_admin_audit (
  id               BIGINT       AUTO_INCREMENT PRIMARY KEY COMMENT '兼同刻稳定排序次键',
  created_at       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '库时间为准（时钟回拨免疫）',
  actor_member_id  BIGINT       NULL COMMENT '真实操作成员；SYSTEM 行为 NULL',
  actor_name       VARCHAR(64)  NOT NULL COMMENT '成员名/账号；系统记作业名（如 system:startup-seed）',
  actor_kind       VARCHAR(8)   NOT NULL DEFAULT 'MEMBER' COMMENT 'MEMBER / SYSTEM',
  action           VARCHAR(64)  NOT NULL COMMENT '动作名（@Audited action 命名域：create_app/update_key_status/login_fail…）',
  resource_type    VARCHAR(32)  NOT NULL COMMENT 'app/api_key/channel/model/route/provider/team/member/identity_source/budget/auth…',
  resource_id      VARCHAR(64)  NULL COMMENT '字符串容纳复合定位（如 app:2、member:7）；无实体动作可空',
  summary          TEXT         NULL COMMENT '掩码+截断 JSON（≤summaryMaxChars 默认 2000，超限带 _truncated:true）',
  result           VARCHAR(4)   NOT NULL COMMENT 'OK / FAIL（失败亦留）',
  code             VARCHAR(32)  NULL COMMENT '失败码（BIZ-*/数据面码）；成功空',
  client_ip        VARCHAR(64)  NULL COMMENT 'ZoneIpUtils.getClientIp()（内部行为空）',
  trace_id         VARCHAR(32)  NULL COMMENT 'ZoneTraceContext 双标识（与平台 access 行互查锚）',
  req_id           VARCHAR(26)  NULL COMMENT '请求标识',
  KEY idx_created (created_at),
  KEY idx_actor (actor_member_id, created_at),
  KEY idx_resource (resource_type, resource_id, created_at),
  KEY idx_action (action, created_at)
) COMMENT '管理操作审计台账（只增；敏感载荷双层掩码后入库）';
