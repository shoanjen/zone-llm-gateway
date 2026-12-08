# Phase 1 Contracts: 应用与密钥页消费的管理面接口（零变更基线）

> **本特性契约结论：零新增、零变更**（spec FR-012）。以下为页面当前消费的接口快照，作为回归基线——实现后这些请求/响应形状必须与今日完全一致（前端字段级 diff 基准）。所有路径前缀 `/api/admin/v1`，签名字段（reqId/timestamp/platform + `Zone-Access-Token` 头）按既有签名链自动附加，本文档略。

## 读接口

### POST `/apps/page`
Req: `{ page, size, keyword? }` → Res: `{ total, records: AppRow[] }`

AppRow: `{ id, appCode, name, status(1|0), qpmLimit, concurrencyLimit, dailyTokenQuota, monthlyTokenQuota, remark?, defaultRouteId?, defaultRouteAlias?, defaultRouteName?, keyCount? }`

### POST `/quota/usage`
Req: `{}` → Res: `[{ appId, dayUsed, monUsed }]`（失败静默降级，用量列显示 `—`）

### POST `/routes/page`
Req: `{ page:1, size:500 }` → Res: `{ records: [{ id, alias, name?, status, maxFailover, remark?, targets[] }] }`（路由选择器/链路预览数据源，仅取 `status===1`）

### POST `/channels/page` + GET `/channels/{id}/models`
链路预览的渠道码/模型名映射数据源（现状不变）

### GET `/apps/{id}/code-samples`
Res: `Record<lang, code>`（接入示例弹窗，三语言）

### POST `/apps/keys/page`
Req: `{ appId, page, size, keyword?, status? }` → Res: `{ total, records: KeyRow[] }`（KeysDrawer 内部，本特性零改动）

## 写接口（行操作，语义不变）

| 端点 | Req | 行为 |
|------|-----|------|
| POST `/apps/create` | `{ appCode, name, qpmLimit, concurrencyLimit, dailyTokenQuota, monthlyTokenQuota, remark }` | 新建应用（工具条入口不变） |
| POST `/apps/update` | `{ id, status }` | 行内启停切换 |
| POST `/apps/default-route` | `{ id, routeId\|null }` | 行内默认路由设置/清除 |
| POST `/apps/keys/issue` | `{ appId, name, owner?, routeId? }` → `{ plaintext }` | 一次性明文签发 |
| POST `/keys/status` | `{ keyId, status }` | 抽屉内启停 |
| POST `/keys/delete` | `{ id }` | 抽屉内删除 |
| POST `/keys/owner` | `{ keyId, owner }` | 抽屉内归属补录 |
| POST `/keys/route` | `{ keyId, routeId\|null }` | 抽屉内改绑 |

## UI 契约（页面呈现，本特性的改造对象）

- 表格列：状态（固定）/ 名称 / 编码 / 限流 / 日配额 / 今日用量 / 月配额 / 默认链 / 密钥 / 操作（固定）；8 个可隐列经「列设置」控制
- 操作列图标语义：🔑 签发密钥 · 📄 接入示例 · ⚡ 默认路由 · ⏻ 启停
- 分页：10/20/50/100，卡内底部 `Pager`；搜索防抖 300ms 回第 1 页
- 空态：无应用（引导新建）/ 无命中（提示调整关键字）两种文案
