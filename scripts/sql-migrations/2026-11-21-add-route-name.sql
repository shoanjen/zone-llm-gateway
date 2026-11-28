-- add-route-name：路由名称（人类可读显示名，可修改；alias 仍为对外调用身份，唯一且不可改）
-- 可空列零破坏迁移；执行方式：mysql -uroot -prootroot zone_llm_gateway < 本文件
ALTER TABLE gw_route
  ADD COLUMN name VARCHAR(64) NULL COMMENT '路由名称' AFTER alias;

-- 存量回填：已知种子别名给描述性名称，其余以 alias 兜底（管理台列表以名称为主标识）
UPDATE gw_route SET name = CASE alias
  WHEN 'glm-4-flash'             THEN '文本主力链'
  WHEN 'glm-4.1v-thinking-flash' THEN '视觉链'
  WHEN 'deepseek-chat'           THEN 'DeepSeek 主力链'
  WHEN 'qwen2.5-7b'              THEN 'Qwen 开源链'
  ELSE alias END
WHERE name IS NULL OR name = '';
