# Tasks

## 1. 数据库迁移

- [x] 1.1 新增迁移脚本 `scripts/sql-migrations/2026-11-21-add-route-name.sql`：`ALTER TABLE gw_route ADD COLUMN name VARCHAR(64) NULL COMMENT '路由名称' AFTER alias`；存量回填（已知 4 个种子别名给描述性名称，其余 name=alias 兜底）
- [x] 1.2 `schema.sql` 基线 `gw_route` 加列；`seed.sql` 4 条种子路由补 name
- [x] 1.3 本地库执行迁移并验证（列存在 + 回填正确：8 条存量路由全部回填）

## 2. 后端

- [x] 2.1 `GwRoute` 加 `name` 字段（MyBatis-Plus 映射自动生效）
- [x] 2.2 `RouteController`：`page()` 记录加 `name`、keyword 扩 name/alias/remark、`create()` 空 name 兜底 alias；确认 `update()` 对 name 可更新（alias 仍置 null）
- [x] 2.3 `AppController`：应用列表 `defaultRouteName`、密钥列表 `routeName` 回显
- [x] 2.4 确认数据面零改动（name 不参与 `ConfigCache` 解析与 `/v1/models`，实体透传自动携带）

## 3. 控制台

- [x] 3.1 `Routes.tsx`：`Route` 接口/`createForm` 加 name；卡片头 name 主标题 + alias mono 次级；新建弹窗「路由名称」必填 + 未手动修改时自动跟随 alias；抽屉加 路由名称/备注；`save()` 先 `PUT /routes/{id}` 基础信息再 PUT targets（修复 maxFailover/remark 丢改缺陷）；检索占位/空态/删除确认文案同步
- [x] 3.2 `Apps.tsx`：默认路由与密钥路由回显改「名称（别名）」（含 KeysDrawer 徽章与两处路由绑定下拉）
- [x] 3.3 `pnpm build` 通过

## 4. 原型同步

- [x] 4.1 `prototype/pages/routes.html`：mock 数据加 name、卡片头模板、新建弹窗字段、抽屉 grid、抽屉标题（检索占位不适用——原型该页本无搜索框，与 channels 等页一致）

## 5. 测试与验收

- [x] 5.1 新增 `RouteControllerTest`（Mockito + TableInfo 预热模式）：create 兜底/自填 name、update 改 name 且 alias 不变、page 记录含 name、keyword wrapper 含 name 条件
- [x] 5.2 全量 `mvn test` 绿（163/163，0 失败；集成测试从新 schema.sql 重建 `_test` 库自动覆盖）+ `pnpm build` 通过
- [x] 5.3 起服浏览器真机走查（2026-11-21）：列表名称+别名区分展示（8 条含 4 条 name=alias 兜底）✓；新建「路由名称」自动带出 alias 且手动改后不再跟随 ✓（创建落库审计 create_route）；抽屉改名「Qwen 备用链 v2」+ maxFailover 3→4 一并落库（gw_route 实查 + 审计 update_route/update_route_targets 各 1 次，原 maxFailover 丢改缺陷确认修复）✓；关键字「主力」命中 3 条（2 名称 + 1 备注）✓；应用页「默认链 文本主力链（glm-4-flash）」✓；密钥 routeName 回显由 RouteControllerTest API 级断言覆盖（KeysDrawer 徽章同 routeLabel 代码路径）；走查用测试路由已删除（恢复 8 条）；原型 pages/routes.html 结构对照一致（原型仍为旧暗色主题——v6 对齐后 React 已切浅色基准，属既有全局差异非本变更引入）
- [x] 5.4 归档留待 owner 指令（与 build-llm-gateway / add-provider-management 现状一致）
