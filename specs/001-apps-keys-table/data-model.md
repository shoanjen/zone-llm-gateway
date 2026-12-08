# Phase 1 Data Model: 应用与密钥页表格化

> 本特性为呈现层重构：**无后端实体/存储变化**。以下均为前端展示模型与客户端状态。

## 实体 1: 应用行（AppRow — 展示模型）

一行 = 一个应用。字段来源：`POST /apps/page` 返回的 `records[]`（契约见 [contracts/admin-api-consumed.md](./contracts/admin-api-consumed.md)）。

| 字段 | 类型 | 列 | 显示/校验规则 |
|------|------|-----|--------------|
| `id` | number | — | 行 key |
| `status` | 1 \| 0 | 状态（固定列） | StatusDot：1=online（success）+ badge「启用」；0=disabled（muted）+ badge「停用」；点击行内切换 |
| `name` | string | 名称（可隐） | fontWeight 500，maxWidth ~140，ellipsis + `title`（含备注） |
| `appCode` | string | 编码（可隐） | `mono` code 样式（bg-elevated + border），ellipsis + `title` |
| `qpmLimit` / `concurrencyLimit` | number | 限流（可隐） | 合并渲染 `QPM {qpm} · 并发 {cc}`，`mono` |
| `dailyTokenQuota` | number | 日配额（可隐） | `>0`：进度条（宽 ~72px）+ `日 {p}%`，`p = min(100, dayUsed/quota*100)`，色：p≥80→`--danger`、p≥50→`--warning`、否则 `--success`；`=0`：无进度条，文本「不限」 |
| `dayUsed`（叠加字段） | number | 今日用量（可隐） | 来自 `/quota/usage` 按 `appId` 映射；缺失/接口失败 → `—` |
| `monthlyTokenQuota` | number | 月配额（可隐） | `>0` → 千分位数值；`=0` →「不限」 |
| `defaultRouteAlias` / `defaultRouteName` / `defaultRouteId` | string \| null | 默认链（可隐） | 有：brand 色 badge `默认链 {名称（别名）\|别名}`；无：`—`；标签规则复用现 `routeLabel()`（名称≠别名时 `名称（别名）`，否则别名） |
| `keyCount` | number | 密钥（可隐） | brand 色计数链接 `N ›`，点击开 `KeysDrawer`；缺失按 0 |
| `remark` | string? | —（不占列） | 并入名称 `title` 悬浮 |

**无记录**: 表内空态行（`colSpan = 2 + 可见列数`）：搜索/筛选语境 → 「关键字「X」没有命中任何应用或编码」；无应用 → 「点击右上角「新建应用」开始接入」。

## 实体 2: 列配置（ColumnPrefs — 客户端本地状态）

| 属性 | 值 |
|------|-----|
| 可隐藏列码 | `name / code / limits / quota / dayUsage / monthQuota / defaultRoute / keys`（8 个） |
| 固定列 | `status`、`actions`（不出现在列设置面板） |
| 存储 | localStorage 键 `gw.apps.columns`，值为隐藏列码 JSON 数组 |
| 初始化 | `JSON.parse` 失败或含未知列码 → 回退 `[]`（全显），不报错 |
| 变更 | 每次勾选/取消即时写回；`colVisible(key) = !hiddenCols.includes(key)` |

## 实体 3: 分页与检索状态（客户端）

| 状态 | 初值 | 行为 |
|------|------|------|
| `page` | 1 | 翻页/搜索/改条数时按规则重置；后端返回 `{total, records}` |
| `size` | 10 | 选项 `10/20/50/100`；变更 → 回第 1 页 |
| `keyword` → `search` | '' | 输入防抖 300ms 写入 `search` 并 `page=1`；检索范围应用名称/编码（后端） |
| `usage` | `{}` | `appId → {day}`，随 `load()` 刷新 |

**越界兜底**: 删除/停用致当前页无数据 → 表内空态可回退翻页（不自动跳页，与现渠道表一致）。

## 实体 4: 密钥工作台（KeysDrawer — 不改动）

- 入口从「卡片行 2 的密钥 N 按钮」迁移为「表格行 密钥 列计数链接」，入参不变（`app{id,appCode,name,status}`）。
- 抽屉内部（表格/分页/搜索/筛选/签发/改绑/启停/删除/归属）零改动；签发后 `drawerTick` 刷新机制保留。

## 状态转移

| 对象 | 转移 | 触发 | 效果 |
|------|------|------|------|
| 应用 status | 1 ↔ 0 | 行内启停按钮（`/apps/update`） | 状态列即时刷新 + 提示「停用（配额/限流即时生效）/已启用」 |
| 应用 defaultRouteId | null ↔ routeId | 行内默认路由按钮（`/apps/default-route`） | 默认链列刷新 + 提示 |
| 密钥数量 | N | 签发/删除后 `load()` | 密钥列计数更新 |
