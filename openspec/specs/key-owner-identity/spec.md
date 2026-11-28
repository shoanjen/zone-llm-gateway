# key-owner-identity Specification

## Purpose

让密钥承载「个人身份」语义：每个团队成员一把 Key，通过结构化的归属人字段（owner）与签发表单落库，支持按人检索与回显，使上百密钥规模下「谁在用哪把 Key、谁的用量异常」可被直接回答。

## Requirements

### Requirement: 密钥归属人字段

`gw_api_key` SHALL 提供 `owner`（归属人）字段：签发时由管理员输入（人名/工号/邮箱前缀，格式由团队约定），长度上限 64 字符，可选（服务型/共享型 Key 允许无归属人）。归属人属于签发身份语义：签发落库后 SHALL NOT 提供普通编辑入口修改；轮换归属人时 SHOULD 签发新 Key 并禁用旧 Key。

#### Scenario: 签发时携带归属人
- **WHEN** 管理员签发密钥并填写名称与归属人
- **THEN** 密钥落库携带 `name` 与 `owner`，签发记录与工作台回显两者

#### Scenario: 归属人可省略
- **WHEN** 管理员签发密钥未填写归属人
- **THEN** 密钥正常签发，`owner` 为 null，回显显示「未设置」

#### Scenario: 签发不传名称保持旧契约
- **WHEN** 管理面 API 调用 `POST /apps/{id}/keys` 且 body 不含 `name`（如内部调用方）
- **THEN** 密钥名称落库为 `default`（与既有行为一致），owner 为 null

#### Scenario: 未设置归属可补录（不覆盖已设置）
- **WHEN** 管理员对 owner 为 null 的密钥调用 `PUT /keys/{keyId}/owner` 补录归属人
- **THEN** 归属落库并回显；对已设置归属的密钥调用同一端点 SHALL 返回冲突错误（服务端强制，防 Key 借用/转让）

### Requirement: 按人检索

密钥工作台的 `keyword` 检索 SHALL 匹配密钥名称、掩码前缀与归属人三列，使「按人找 Key」在单输入框内完成。

#### Scenario: 按归属人检索
- **WHEN** 在密钥工作台搜索框输入某人标识（如「张伟」或工号）
- **THEN** 返回该人名下（owner 命中）的全部密钥，分页正确

#### Scenario: 检索同时命中多列
- **WHEN** keyword 同时与某 Key 的 name 及另一把 Key 的 owner 匹配
- **THEN** 两把 Key 均出现在结果中

### Requirement: 工作台归属回显

密钥工作台表格 SHALL 展示「归属」列：已设置显示归属人文本，未设置显示「未设置」占位，占位不误导为数据值。

#### Scenario: 工作台归属列回显
- **WHEN** 管理员打开某应用的密钥工作台
- **THEN** 每行显示归属人（或「未设置」占位），与签发/检索语义一致
