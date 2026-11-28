-- =====================================================================
-- zone-llm-gateway · 建库建表（MySQL 8.4.5，utf8mb4）
-- 13 表：app / api_key / channel / model / route / route_target /
--        request_log / usage_stat_day / quota_checkpoint / admin_user /
--        audit_log / notification / provider
-- 用法：mysql -uroot -prootroot < schema.sql
-- =====================================================================

CREATE DATABASE IF NOT EXISTS zone_llm_gateway DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE zone_llm_gateway;

-- 1. 应用（限流/配额默认值挂应用）
CREATE TABLE IF NOT EXISTS gw_app (
  id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
  app_code             VARCHAR(32)  NOT NULL COMMENT '应用编码',
  name                 VARCHAR(64)  NOT NULL COMMENT '应用名',
  status               TINYINT      NOT NULL DEFAULT 1 COMMENT '1启用 0禁用',
  qpm_limit            INT          NOT NULL DEFAULT 60 COMMENT '每分钟请求数限制',
  concurrency_limit    INT          NOT NULL DEFAULT 10 COMMENT '并发数限制',
  daily_token_quota    BIGINT       NOT NULL DEFAULT 1000000 COMMENT '日 token 配额，0=不限',
  monthly_token_quota  BIGINT       NOT NULL DEFAULT 0 COMMENT '月 token 配额，0=不限',
  default_route_id     BIGINT       NULL COMMENT '应用默认路由链（NULL=未设置，走全局 alias 匹配）',
  remark               VARCHAR(255) NULL,
  created_at           DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at           DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_app_code (app_code)
) COMMENT '应用';

-- 2. API Key（只存哈希）
CREATE TABLE IF NOT EXISTS gw_api_key (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  app_id        BIGINT       NOT NULL,
  route_id      BIGINT       NULL COMMENT '密钥级路由覆盖（NULL=跟随应用默认）',
  name          VARCHAR(64)  NOT NULL DEFAULT 'default',
  owner         VARCHAR(64)  NULL COMMENT '归属人（人名/工号/邮箱前缀，签发时落定）',
  key_prefix    VARCHAR(24)  NOT NULL COMMENT '确定性头 12 位 + 尾 4 位（16 字符），展示格式化为 head…tail',
  salt          CHAR(16)     NOT NULL,
  key_hash      CHAR(64)     NOT NULL COMMENT 'SHA-256(salt+plaintext)',
  status        TINYINT      NOT NULL DEFAULT 1 COMMENT '1启用 0禁用',
  expire_at     DATETIME     NULL,
  last_used_at  DATETIME     NULL,
  created_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_by    VARCHAR(32)  NULL,
  UNIQUE KEY uk_key_hash (key_hash),
  KEY idx_key_prefix (key_prefix),
  KEY idx_app_id (app_id)
) COMMENT 'API 密钥';

-- 3. 上游渠道
CREATE TABLE IF NOT EXISTS gw_channel (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  code              VARCHAR(32)  NOT NULL COMMENT '渠道编码',
  name              VARCHAR(64)  NOT NULL,
  provider          VARCHAR(16)  NOT NULL COMMENT 'zhipu/deepseek/siliconflow/openai_compat/mock',
  base_url          VARCHAR(255) NULL COMMENT 'mock 渠道为空',
  timeout_ms        INT          NOT NULL DEFAULT 120000,
  credential_mode   VARCHAR(16)  NOT NULL DEFAULT 'ENV_REF' COMMENT 'ENV_REF/ENCRYPTED/NONE',
  credential_ref    VARCHAR(128) NULL COMMENT 'ENV_REF: 环境变量名',
  credential_cipher TEXT         NULL COMMENT 'ENCRYPTED: base64(iv||aes-gcm(ciphertext))',
  status            TINYINT      NOT NULL DEFAULT 1 COMMENT '1启用 0禁用（启动时凭据缺失→2待配置）',
  extra             JSON         NULL COMMENT 'mock: chunkIntervalMs/totalTokens/failRate/failCode',
  created_at        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_channel_code (code)
) COMMENT '上游渠道';

-- 4. 渠道下的模型
CREATE TABLE IF NOT EXISTS gw_model (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  channel_id     BIGINT       NOT NULL,
  model_name     VARCHAR(64)  NOT NULL COMMENT '上游真实模型名',
  capability     VARCHAR(16)  NOT NULL DEFAULT 'chat' COMMENT 'chat/vision/embedding',
  context_length INT          NULL,
  price_in       DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '元/百万 tokens（输入）',
  price_out      DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '元/百万 tokens（输出）',
  status         TINYINT      NOT NULL DEFAULT 1,
  remark         VARCHAR(255) NULL,
  UNIQUE KEY uk_channel_model (channel_id, model_name)
) COMMENT '渠道模型';

-- 5. 对外路由别名（/v1/models 即本表启用项）
CREATE TABLE IF NOT EXISTS gw_route (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  alias         VARCHAR(64) NOT NULL COMMENT '对外模型名',
  name          VARCHAR(64) NULL COMMENT '路由名称（人类可读显示名，可修改；不参与调用语义）',
  max_failover  INT         NOT NULL DEFAULT 3 COMMENT '单请求最大切换候选数',
  status        TINYINT     NOT NULL DEFAULT 1,
  remark        VARCHAR(255) NULL,
  UNIQUE KEY uk_route_alias (alias)
) COMMENT '路由别名';

-- 6. 路由候选（容灾链）
CREATE TABLE IF NOT EXISTS gw_route_target (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  route_id   BIGINT  NOT NULL,
  channel_id BIGINT  NOT NULL,
  model_id   BIGINT  NOT NULL,
  priority   INT     NOT NULL DEFAULT 100 COMMENT '小者先试',
  weight     INT     NOT NULL DEFAULT 100 COMMENT '同 priority 内加权随机',
  degraded   TINYINT NOT NULL DEFAULT 0 COMMENT '1=跨模型降级候选',
  enabled    TINYINT NOT NULL DEFAULT 1,
  UNIQUE KEY uk_route_target (route_id, channel_id, model_id),
  KEY idx_route_id (route_id)
) COMMENT '路由候选';

-- 7. 请求日志（保留 90 天）
CREATE TABLE IF NOT EXISTS gw_request_log (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  trace_id          CHAR(26)  NOT NULL,
  app_id            BIGINT    NOT NULL,
  api_key_id        BIGINT    NULL COMMENT 'Playground 等内部调用为空',
  client_ip         VARCHAR(64) NULL,
  alias             VARCHAR(64) NOT NULL,
  route_id          BIGINT    NULL,
  route_source      VARCHAR(10) NULL COMMENT '解析来源：KEY/APP/GLOBAL',
  channel_id        BIGINT    NULL COMMENT '最终成功渠道，全败为 NULL',
  upstream_model    VARCHAR(64) NULL,
  http_status       INT       NOT NULL,
  gw_code           VARCHAR(32) NULL,
  prompt_tokens     INT       NOT NULL DEFAULT 0,
  completion_tokens INT       NOT NULL DEFAULT 0,
  total_tokens      INT       NOT NULL DEFAULT 0,
  estimated         TINYINT   NOT NULL DEFAULT 0,
  cost              DECIMAL(12,4) NULL COMMENT '成本快照（事件时刻单价折算，重算口径）',
  ttft_ms           INT       NULL,
  latency_ms        INT       NOT NULL DEFAULT 0,
  retried           TINYINT   NOT NULL DEFAULT 0,
  attempts_json     JSON      NULL COMMENT '每跳候选: [{channel,code,costMs}...]',
  summary           TEXT      NULL COMMENT '请求摘要（脱敏截断）',
  created_at        DATETIME  NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_trace_id (trace_id),
  KEY idx_app_time (app_id, created_at),
  KEY idx_channel_time (channel_id, created_at),
  KEY idx_alias_time (alias, created_at),
  KEY idx_created (created_at)
) COMMENT '请求日志';

-- 8. 日聚合（应用×别名×渠道×日）
CREATE TABLE IF NOT EXISTS gw_usage_stat_day (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  stat_date         DATE        NOT NULL,
  app_id            BIGINT      NOT NULL,
  alias             VARCHAR(64) NOT NULL,
  channel_id        BIGINT      NULL,
  request_count     INT         NOT NULL DEFAULT 0,
  success_count     INT         NOT NULL DEFAULT 0,
  prompt_tokens     BIGINT      NOT NULL DEFAULT 0,
  completion_tokens BIGINT      NOT NULL DEFAULT 0,
  total_tokens      BIGINT      NOT NULL DEFAULT 0,
  cost              DECIMAL(12,4) NOT NULL DEFAULT 0,
  ttft_avg_ms       INT         NULL,
  latency_avg_ms    INT         NULL,
  UNIQUE KEY uk_stat_day (stat_date, app_id, alias, channel_id)
) COMMENT '日聚合';

-- 9. 配额 checkpoint（Redis 为实时真源，本表用于恢复/对账）
CREATE TABLE IF NOT EXISTS gw_quota_checkpoint (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  app_id      BIGINT      NOT NULL,
  period_type TINYINT     NOT NULL COMMENT '1=日 2=月',
  period      VARCHAR(16) NOT NULL COMMENT '2026-11-13 / 2026-11',
  tokens_used BIGINT      NOT NULL DEFAULT 0,
  updated_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_quota (app_id, period_type, period)
) COMMENT '配额 checkpoint';

-- 10. 管理员
CREATE TABLE IF NOT EXISTS gw_admin_user (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  username      VARCHAR(32)  NOT NULL,
  password_hash VARCHAR(100) NOT NULL COMMENT 'bcrypt',
  status        TINYINT      NOT NULL DEFAULT 1,
  last_login_at DATETIME     NULL,
  UNIQUE KEY uk_admin_username (username)
) COMMENT '管理员';

-- 11. 审计日志（保留 1 年）
CREATE TABLE IF NOT EXISTS gw_audit_log (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  admin_user_id BIGINT      NOT NULL,
  username      VARCHAR(32) NOT NULL DEFAULT '',
  action        VARCHAR(64) NOT NULL,
  resource_type VARCHAR(32) NOT NULL,
  resource_id   VARCHAR(32) NULL,
  before_json   JSON        NULL,
  after_json    JSON        NULL,
  ip            VARCHAR(64) NULL,
  created_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_created (created_at)
) COMMENT '管理操作审计';

-- 12. 通知（告警中心）
CREATE TABLE IF NOT EXISTS gw_notification (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  level         VARCHAR(8)   NOT NULL DEFAULT 'info' COMMENT 'info/warning/critical',
  type          VARCHAR(32)  NOT NULL COMMENT 'channel_fail/balance_exhausted/quota_usage/high_error_rate',
  title         VARCHAR(128) NOT NULL,
  content       VARCHAR(512) NOT NULL,
  resource_type VARCHAR(32)  NULL,
  resource_id   VARCHAR(32)  NULL,
  read_status   TINYINT      NOT NULL DEFAULT 0 COMMENT '0未读 1已读',
  created_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  read_at       DATETIME     NULL,
  KEY idx_read_status (read_status, created_at)
) COMMENT '告警通知';

-- 13. 上游厂商（渠道表单下拉数据源；adapter 决定流量分发的适配器类型）
CREATE TABLE IF NOT EXISTS gw_provider (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  code         VARCHAR(32)  NOT NULL COMMENT '厂商编码（渠道 provider 引用）',
  display_name VARCHAR(64)  NOT NULL COMMENT '显示名（下拉展示中文）',
  adapter      VARCHAR(32)  NOT NULL DEFAULT 'openai_compat' COMMENT '适配器类型：zhipu/deepseek/siliconflow/openai_compat/mock',
  base_url     VARCHAR(255) NULL COMMENT '默认 base_url 占位（mock 为空）',
  env_key      VARCHAR(128) NULL COMMENT '默认凭据环境变量名占位（mock 为空）',
  status       TINYINT      NOT NULL DEFAULT 1 COMMENT '1启用 0禁用（停用后渠道表单下拉不展示）',
  remark       VARCHAR(255) NULL,
  created_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_provider_code (code)
) COMMENT '上游厂商';
