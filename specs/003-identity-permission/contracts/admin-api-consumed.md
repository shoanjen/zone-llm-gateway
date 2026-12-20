# Phase 1 Contracts: 存量消费端点零变化基线 + 受控增量

> 本特性触碰的存量端点分两类：**形状零变化**（回归基线，实现后必须与今日逐字段一致）与**受控增量**（只加字段/改内部实现，存量字段不动）。前端做字段级 diff 验收（specs/001 先例）。

## 形状零变化（回归基线）

以下端点本批不改出/入参形状；内部实现变化（读表切换、鉴权链扩展）不得外溢：

| 端点 | 消费方 | 本批内部变化（对外不可见） |
|------|--------|---------------------------|
| POST `/auth/login` | Login.tsx | 校验对象 gw_admin_user → gw_member（形状不变） |
| POST `/auth/logout` | Shell 登出 | 不变 |
| POST `/apps/page` `/apps/create` `/apps/update` `/apps/default-route` `/apps/keys/issue` `/apps/keys/page` | Apps.tsx / KeysDrawer | 读 gw_app 不变；keys/issue 内部落 owner_member_id/issued_by |
| POST `/keys/status` `/keys/delete` `/keys/route` | KeysDrawer | 不变 |
| POST `/channels/**` `/models/**` `/providers/**` `/routes/**` `/stats/**` `/monitor/**` `/notifications/**` | 各页 | 不变 |
| GET `/apps/{id}/code-samples` | 接入示例弹窗 | 不变 |
| GET `/logs/{traceId}` | 日志归因弹层 | 不变 |
| GET `/stats/cost/export.csv` | Stats CSV | 不变 |
| 数据面 `POST /v1/chat/completions`、`GET /v1/models(/{model})` | OpenAI SDK | **零变化**（SC-008 回归：非流式键集/流式帧/usage/[DONE]/错误体/`X-Gw-Trace-Id` 全维度） |

## 受控增量（只加不改）

### GET `/auth/me` → AdminMeRes 扩展

```json
{ "uid": 1, "username": "admin",
  "name": "管理员", "globalRole": "PLATFORM_ADMIN",
  "teams": [{ "teamId": 1, "teamName": "默认团队", "teamRole": "MEMBER" }] }
```
存量 `uid`/`username` 字段名与语义不变；旧前端（未升级）只读前两字段，行为不变。

### ApiKeyRes 增量字段

```json
{ "...既有字段不动...": null,
  "ownerMemberId": 3 | null,
  "ownerDisplay": "张三（成员名）| 存量手填文本 | \"—\"",
  "issuedBy": "admin（操作成员 username）" }
```

### AppRes 增量字段

```json
{ "...既有字段不动...": null, "teamId": 1 | null, "teamName": "默认团队 | null" }
```

### POST `/keys/owner` 语义升级（入参形状不变）

`{ keyId, owner }` → `owner` 从"自由文本"变为"成员 id（字符串化）"；不存在的成员 id → BIZ-4004；语义=移交（历史用量留在原成员名下，FR-009）。前端 KeysDrawer 同步改选人控件（成员选择器）。

### 内部签发路径

- Playground 种子/演示数据签发：`created_by='system'`，owner_member_id/issued_by 为 NULL（系统签发语义）；
- 管理面/门户人工签发：`created_by = 当前操作成员 username`（替代写死 admin，FR-016）。

## 分页钳制统一（行为变化登记）

团队/项目/成员/密钥四域仓储 page-size 钳制从 `min(size,500|200)` → `min(size,1000)`（research D10）。前端页大小档位不变（≤100），实际行为对现网用户无感；>500 密钥/应用的环境从"单页截断"变为完整分页（SC-006）。渠道/模型/路由钳制不动。
