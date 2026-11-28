# Design

## Context

「以密钥代表某个人」是已确认的运营模式。当前实现的三处缺口：签发直写 `name='default'` 不可输入（PlaygroundController 前端签发调用 `POST body {name:'default'}`）；`gw_api_key` 无归属人字段；工作台检索只覆盖 name/key_prefix。前端 KeysDrawer 抽屉（上一轮交付）已具备搜索/筛选/分页骨架，本变更是其上的数据模型与表单增强。项目无独立用户体系（管理面单账号），owner 采用自由文本而非用户表外键。

## Goals / Non-Goals

**Goals:**
- `gw_api_key.owner` 可空字段：签发输入、检索覆盖、工作台回显
- 签发体验升级：名称 + 归属人表单化（替换固定 default 直签）
- 兼容：API 不传 name 保持 `default`；owner 可空；存量行为不变

**Non-Goals:**
- 不引入独立用户/成员表与登录体系（owner 是自由文本身份标识）
- 不做 owner 与 `gw_request_log` 的用量聚合视图（查询侧 join `api_key_id` 即可推导，列为后续）
- 不做签发后 owner 修改入口（身份语义：换人 = 签新 Key 禁旧 Key）

## Decisions

### D1：owner 为自由文本列，非用户表外键

`owner VARCHAR(64) NULL`。团队可能用工号、人名、邮箱前缀等任意约定；引入成员表与外键会强制先建「成员管理」能力，超出当前需求。格式约定交给团队（占位文案提示）。

### D2：签发表单化（BREAKING 仅限管理台交互）

- 后端：`POST /apps/{id}/keys` body 新增可选 `name`/`owner`（`name` 缺省 `default` 保持旧契约——Playground 等内部调用方不传即不受影响）。
- 前端：签发按钮改为弹窗表单（复用共享 Field 组件：名称必填校验 + 归属人选填 + 路由绑定可后置在工作台改绑），确认后走同一 API 并弹出一次性明文 Modal（既有流程）。
- 明文展示 Modal 补充归属回显（`名称 · 归属人`），便于核对签发对象。

### D3：检索与回显

- `keys` 接口 keyword 语义扩展：`name LIKE / key_prefix LIKE / owner LIKE` 三列 OR。
- records 回显 `owner`（null 显示「未设置」占位，前端负责占位渲染）。
- 工作台搜索框 placeholder 更新为「搜索密钥名称 / 归属人 / 掩码」。

### D4：签发后 owner 不提供修改入口

身份语义决策（spec R1）：owner 随签发落定。改为可编辑会引入「Key 借用/转让」的审计灰色地带；轮换 = 签新禁旧，审计链清晰。该决策如未来需要放开，属新能力（key-owner-transfer）。

## Risks / Trade-offs

- **签发表单化增加一步输入**：对「快速临时 Key」场景多一次键入；缓解：名称默认可留空交由后端 default？——否，名称必填（可读性优先）；团队可输入 `temp-xxx` 规范临时 Key。
- **owner 无格式校验**：自由文本由团队约定；不做格式校验（避免硬编码某公司的工号规则）。
- **存量 default 名称 Key 无法补录 owner**：不做批量补录入口；如需，走 API 逐个处理（后续可选）。
