-- 日志栈迁移至工作区日志平台（2026-11-29）：
-- 调用日志/审计/站内通知三模块退役，明细检索与审计追溯移交 zone-log-platform
-- （access/audit 流 TTL 90/365 天保障保留期；聚合 gw_usage_stat_day 由事件流实时 upsert +
--   夜间以平台 access 流重算纠偏，checkpoint 等其余 10 表不动）。

DROP TABLE IF EXISTS gw_request_log;
DROP TABLE IF EXISTS gw_audit_log;
DROP TABLE IF EXISTS gw_notification;
