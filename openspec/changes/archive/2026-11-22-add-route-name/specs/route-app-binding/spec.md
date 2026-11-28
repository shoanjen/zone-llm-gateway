# Spec Delta: route-app-binding

## Purpose

应用默认路由与 API Key 路由覆盖的回显此前只有 alias；路由名称（name）落地后，回显 SHALL 同时携带 name，供控制台以「名称（别名）」区分同首模型的多条链路。

## MODIFIED Requirements

### Requirement: 绑定信息回显

应用列表与密钥列表 SHALL 回显路由绑定：应用显示默认路由的 alias 与 name（或 null，语义为未设置）；密钥显示绑定路由的 alias 与 name（或 null，语义为跟随应用）。name 为路由名称，仅用于展示区分，不影响三层解析语义。

#### Scenario: 应用与密钥回显绑定

- **WHEN** 管理面查询应用列表 / 某应用的密钥列表
- **THEN** 响应包含默认路由 alias 与 name（或 null）以及各密钥路由的 alias 与 name（或 null）
