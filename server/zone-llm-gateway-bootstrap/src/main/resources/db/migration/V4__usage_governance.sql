-- =====================================================================
-- V4 · 用量治理与成本分摊（批 3a，specs/004-usage-governance/data-model.md）
-- 零新表：日聚合表扩归因维度（换唯一键）、密钥公平使用三限额列、
--         团队/项目预算三列（金额口径，账期=自然月，用量日账实读不落列）
-- 存量零回填：历史行 key_id=0 即「未归因」桶；预算/限额 NULL/默认=关闭，升级零感知
-- 落地后冻结：已应用迁移不可改任何字符（V2 checksum 教训）
-- =====================================================================

-- 1. 日聚合归因维度（data-model §1）
ALTER TABLE gw_usage_stat_day
  ADD COLUMN key_id          BIGINT NOT NULL DEFAULT 0 COMMENT '归因密钥 id；0=未归因桶（升级前历史/无密钥路径）',
  ADD COLUMN owner_member_id BIGINT NOT NULL DEFAULT 0 COMMENT '事件时刻密钥归属成员快照；0=未归因（移交/停用不改历史）';

-- 唯一键扩维（重算窗口内新行按含 key 维度 upsert）
ALTER TABLE gw_usage_stat_day
  DROP INDEX uk_stat_day,
  ADD UNIQUE KEY uk_stat_day (stat_date, app_id, alias, channel_id, key_id);

-- 2. 密钥公平使用三限额（data-model §2；NULL=不设限=仅项目级约束，行为零变化）
ALTER TABLE gw_api_key
  ADD COLUMN qpm_limit        INT    NULL COMMENT '每分钟调用上限（NULL/0=不设限）',
  ADD COLUMN concurrency_limit INT   NULL COMMENT '并发上限（NULL/0=不设限）',
  ADD COLUMN daily_token_quota BIGINT NULL COMMENT '每日 token 上限（NULL/0=不设限；判定滞后≤1 分钟=日账微批+短缓存）';

-- 3. 项目预算（data-model §3；budget_limit NULL=未设；-1 为管理面解限哨兵不落列）
ALTER TABLE gw_app
  ADD COLUMN budget_limit     DECIMAL(12,2) NULL COMMENT '月度金额预算（元，与成本分摊同口径）；NULL=未设',
  ADD COLUMN budget_alert_pct INT NOT NULL DEFAULT 80 COMMENT '预警阈值百分比（1-100）',
  ADD COLUMN budget_hard_stop TINYINT NOT NULL DEFAULT 0 COMMENT '超预算硬停 1=拒新调用 0=只亮灯；开启须已设预算';

-- 4. 团队预算（同型三列；判定链=项目层→团队层，错误信息点名层级）
ALTER TABLE gw_team
  ADD COLUMN budget_limit     DECIMAL(12,2) NULL COMMENT '月度金额预算（元）；NULL=未设',
  ADD COLUMN budget_alert_pct INT NOT NULL DEFAULT 80 COMMENT '预警阈值百分比（1-100）',
  ADD COLUMN budget_hard_stop TINYINT NOT NULL DEFAULT 0 COMMENT '超预算硬停 1/0；与项目层独立判定，任一命中即拒';
