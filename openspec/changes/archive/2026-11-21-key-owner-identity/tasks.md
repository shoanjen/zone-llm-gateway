# Tasks

## 1. 数据库迁移

- [x] 1.1 增量迁移文件 `scripts/sql-migrations/`：`ALTER TABLE gw_api_key ADD COLUMN owner VARCHAR(64) NULL COMMENT '归属人（人名/工号，签发身份语义，签发后不修改）' AFTER name`；同步 `schema.sql` 基线（gw_api_key 建表加列）
- [x] 1.2 本地库执行迁移并验证列存在；实体 `GwApiKey` 增加 `owner` 字段

## 2. 管理面 API

- [x] 2.1 `AppController.issueKey`：body 支持 `name`（缺省 `default`）与 `owner`（可空，≤64 字符截断或校验拒绝）落库；records 无变更（签发响应沿用 id/name/plaintext/keyDisplay，补充 `owner`）
- [x] 2.2 `AppController.keys` 分页：keyword 检索扩展 `owner LIKE`（name/key_prefix/owner 三列 OR）；records 回显 `owner`
- [x] 2.3 单测（AppRouteBindingTest 或新建 KeyOwnerTest）：签发带 name+owner 落库、不传 name 落库 default、owner≤64 校验、keyword 三列命中（owner 命中场景单测）、回显 owner

## 3. 控制台

- [x] 3.1 `Apps.tsx`：签发改为弹窗表单（Field 复用：密钥名称必填 + 归属人选填，占位「如 zhang.wei / 张伟」）；确认后 POST `{name, owner}` 并弹一次性明文 Modal（明文区回显 `名称 · 归属人`）
- [x] 3.2 `KeysDrawer.tsx`：表格加「归属」列（owner 文本 / 「未设置」灰占位）；搜索 placeholder 更新为「搜索密钥名称 / 归属人 / 掩码」；底部命名建议文案对齐归属语义
- [x] 3.3 `pnpm build` 通过

## 4. 验收

- [x] 4.1 全量后端测试 + 前端 build 通过
- [x] 4.2 浏览器验收：签发（名称+归属人）→ 工作台「归属」列回显 → 按归属人检索命中 → 未设归属显示「未设置」；截图对照
- [x] 4.3 更新 `docs/03-路由绑定应用与密钥.md` 或追加 `docs/04-密钥归属人身份.md`（签发 API 字段、检索语义、轮换约定）
