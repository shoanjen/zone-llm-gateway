-- key-owner-identity：密钥归属人（签发身份语义，签发后不修改）
ALTER TABLE gw_api_key
  ADD COLUMN owner VARCHAR(64) NULL COMMENT '归属人（人名/工号/邮箱前缀，签发时落定）' AFTER name;
