# Phase 1 Contracts: 本页消费的管理面接口契约（既有端点，字段零变化基线）

> 性质：**只读基线**——本特性后端零改动，本文件将现行契约（以 web/src 现网调用为源）固化为本页的实现依据，
> 防止实现期间无意识改字段。所有路径前缀 `/api/admin/v1`；鉴权与签名（Zone-Auth-Token + Zone-Access-Token）
> 由既有 `web/src/api/client.ts` 统一附加，页面代码零感知。错误语义：HTTP 200 + ZoneResult（success 判定），BIZ 码体系现行不变。

## 读接口

### POST /routes/page —— 路由分页（含整链与引用数）

```jsonc
// 请求
{ "page": 1, "size": 10, "keyword": "可选，名称/别名/备注" }
// 响应 data
{
  "total": 5,
  "records": [ {
    "id": 1, "alias": "glm-4-flash", "name": "文本主力链",
    "maxFailover": 3, "status": 1, "remark": "…", "refCount": 2,
    "targets": [ { "channelId": 1, "modelId": 11, "priority": 100, "weight": 100, "degraded": 0, "enabled": 1 } ]
  } ]
}
```
页面用法：进入页面加载（size 取常量上限一页拉全，现行页面即 size=10 分页——本页改为一次性拉全量以支撑路由区列表 + 画布直取，规模为个位数~数十条路由，符合 size 上限约束）；keyword 用于路由区实时搜索（debounce 300ms，现行行为保持）。

### POST /channels/page —— 渠道分页（分组头数据源）

```jsonc
// 请求
{ "page": 1, "size": 500 }   // 现行 Routes 页既有用法：一次拉全
// 响应 data.records[]
{ "id": 1, "code": "zhipu-01", "name": "智谱", "provider": "zhipu", "status": 1 }
```

### POST /models/page —— 模型分页（模型库数据源；**实测契约：channelId 必填**，ModelsPageReq @NotNull）

```jsonc
// 请求（channelId 必填——不可一次拉全量，逐渠道并发拉取）
{ "page": 1, "size": 500, "channelId": 1, "keyword": "可选", "capability": "可选 chat|vision|embedding" }
// 响应 data.records[]
{ "id": 11, "channelId": 1, "modelName": "glm-4-flash", "capability": "chat",
  "contextLength": 128000, "priceIn": 0, "priceOut": 0, "status": 1, "remark": "…" }
```
页面用法：routes/channels 并发拉取后，按渠道**并发**调 models/page（channelId=各渠道）并前端汇总；分组/搜索/筛选/已入链置灰在前端做。（2026-12-08 修订：设计期假设「一次拉全量」与实际契约不符，按契约不变承诺第 4 条以实测为准回改本文档，前端改逐渠道并发。）

## 写接口

### POST /routes/update —— 更新路由基础信息 / 启停（部分字段）

```jsonc
{ "id": 1, "name": "文本主力链", "maxFailover": 3, "remark": "…" }   // 编辑保存第 1 步
{ "id": 1, "status": 0 }                                              // 路由区行内启停
```

### POST /routes/targets —— 整链写入（第 2 步，priority 按数组顺序生成）

```jsonc
{ "routeId": 1, "targets": [
  { "channelId": 1, "modelId": 11, "priority": 100, "weight": 100, "degraded": 0, "enabled": 1 },
  { "channelId": 3, "modelId": 31, "priority": 200, "weight": 100, "degraded": 1, "enabled": 1 }
] }
```
页面用法：画布数组顺序 → priority = (下标+1)×100；weight/degraded 取节点面板值；enabled 透传原值。

### POST /routes/create —— 新建路由（草稿态保存第 1 步）

```jsonc
{ "alias": "smoke-link-01", "name": "冒烟测试链", "maxFailover": 3, "remark": "…", "status": 1 }
```
alias 唯一性由后端强校验；页面在保存前已做前端唯一性预检（FR-010）。

### POST /routes/delete —— 删除路由（行内删除，经确认层）

```jsonc
{ "id": 5 }
```

## 契约不变承诺

1. 上述字段名/类型/语义一个都不改、不新增、不废弃（含 `enabled` 透传）。
2. 数据面 `/v1/**` 与本页零接触，天然零变化。
3. 错误处理沿用现行约定：ZoneResult 非 success → client.ts 抛错 → 页面 toast 提示，无新增错误码。
4. 若实现期间发现契约与本文件不符：以实际契约为准并回改本文件，**不得改后端**。
