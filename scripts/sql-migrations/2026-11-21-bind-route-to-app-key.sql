-- bind-route-to-app-key：路由绑定应用与密钥（可空列，零破坏迁移）
-- 执行方式：mysql -uroot -prootroot zone_llm_gateway < 本文件
ALTER TABLE gw_app
  ADD COLUMN default_route_id BIGINT NULL COMMENT '应用默认路由链（NULL=未设置，走全局 alias 匹配）' AFTER monthly_token_quota,
  ADD KEY idx_app_default_route (default_route_id);

ALTER TABLE gw_api_key
  ADD COLUMN route_id BIGINT NULL COMMENT '密钥级路由覆盖（NULL=跟随应用默认）' AFTER app_id,
  ADD KEY idx_key_route (route_id);

ALTER TABLE gw_request_log
  ADD COLUMN route_source VARCHAR(10) NULL COMMENT '解析来源：KEY/APP/GLOBAL（绑定解析观测）' AFTER route_id;
