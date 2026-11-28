# Proposal

## Why

「以密钥代表某个人的身份」已是明确的运营模式：团队成员每人一把 Key，调用归属到人。当前 `gw_api_key` 只有非结构化的 `name`（且签发时固定写死 `default`，无法输入），归属人信息无处落，上百密钥规模下「这个人用的是哪把 Key、谁的用量异常」无法回答。

## What Changes

- `gw_api_key` 新增 `owner VARCHAR(64) NULL`（归属人：人名/工号/邮箱前缀，由团队自行约定格式）。
- 签发流程升级：**BREAKING**（管理台交互）——签发从「一键 default」直签改为弹窗表单（密钥名称必填 + 归属人选填），替代固定 `name='default'`；管理面 API `POST /apps/{id}/keys` 的 body 新增可选 `name`/`owner` 字段（不传时保持旧行为 name=default）。
- 密钥工作台（KeysDrawer）：`keyword` 检索扩展匹配 `owner`（一名多 Key / 按人找 Key）；表格新增「归属」列；签发记录回显 `owner`。
- 管理面 API：`GET /apps/{id}/keys` records 回显 `owner`；分页 keyword 语义扩展（name/key_prefix/owner 三列）。
- 数据面不做改动：调用归属已通过 `gw_request_log.api_key_id` 落库，按人聚合用量在查询侧 join 推导，不冗余存储。

## Capabilities

### New Capabilities
- `key-owner-identity`: 密钥归属人身份能力——owner 字段、签发表单（名称必填 + 归属人选填）、按人检索、工作台回显。

### Modified Capabilities

（无。既有 route-app-binding 能力（Key 路由覆盖）与 owner 相互独立、互不影响。）

## Impact

- **DB**：`gw_api_key` 加列 `owner VARCHAR(64) NULL`（迁移文件 + schema.sql 基线同步）。
- **后端（gateway-admin）**：`AppController.issueKey`（body 支持 `name`/`owner`）、`AppController.keys`（keyword 三列 like + records 回显 owner）。
- **前端**：`Apps.tsx` 签发弹窗（新）；`KeysDrawer.tsx`「归属」列 + 搜索提示文案更新。
- **兼容性**：owner 可空，存量 Key 行为不变；`POST /apps/{id}/keys` 不传 `name` 时保持 `default` 旧契约（Playground 等内部调用方不受影响）。
