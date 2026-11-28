# Proposal

## Why

路由管理列表目前仅以 alias（对外模型名）作为卡片标识。实践中 alias 通常按链路首个模型命名（种子数据即 `glm-4-flash`、`deepseek-chat` 等），且 route-app-binding 落地后同一首模型会派生多条链，列表出现多条「同名/近名」行，无法快速分辨目标路由。需要为路由增加人类可读、可修改的显示名称作为列表主标识。

## What Changes

- `gw_route` 新增 `name VARCHAR(64) NULL`（路由名称）：可空列零破坏迁移；**不加唯一键**——它是显示标签，不是调用身份。
- 管理面：创建路由 name 缺省兜底为 alias；更新可改 name（alias 保持不可改）；列表回显 name；keyword 检索扩为 name/alias/remark。
- 控制台路由页：卡片以路由名称为主标题、alias 保留 mono 次级展示；新建弹窗加「路由名称」必填项（未手动修改时自动跟随 alias 输入，符合自动带出偏好）；编辑抽屉增加 路由名称/备注 编辑，并修复基础信息（maxFailover/remark）不落盘的存量缺陷（`save()` 此前只 PUT targets）；检索占位与空态/删除确认文案同步。
- 应用/密钥列表回显绑定路由时增发 `defaultRouteName`/`routeName`，前端以「名称（别名）」展示。
- 数据面零改动：`/v1/models`、三层解析、`/v1/chat/completions` 均不受影响（name 不参与任何调用语义）；`ConfigCache` 实体透传自动携带 name，写路径既有 `invalidate()` 热生效（≤5s）不变，Redis 无需变更。

## Capabilities

### Modified Capabilities

- `admin-api`：路由管理 requirement 增加 name 字段语义（创建兜底/可改名/检索范围/回显）。
- `console-ui`：路由管理页新增「路由名称展示与编辑」requirement（列表主标识、表单自动带出、抽屉改名、名称检索）。

### New Capabilities

（无）

## Impact

- **DB**：新迁移 `scripts/sql-migrations/2026-11-21-add-route-name.sql`（ALTER + 存量回填：已知 4 个种子别名给描述性名称，其余 name=alias 兜底）；`schema.sql` 基线加列；`seed.sql` 种子补 name。
- **gateway-dao**：`GwRoute` 加 `name` 字段（MyBatis-Plus 映射自动生效）。
- **gateway-admin**：`RouteController`（列表/创建/检索）、`AppController`（`defaultRouteName`/`routeName` 回显）。
- **web**：`Routes.tsx`、`Apps.tsx`。
- **prototype**：`pages/routes.html` 同步（卡片头/新建弹窗/抽屉/mock 数据/检索占位）。
- **测试**：新增 `RouteControllerTest`；全量 `mvn test`（集成测试从新 schema.sql 重建 `_test` 库自动覆盖）。
