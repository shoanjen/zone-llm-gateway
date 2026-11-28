# route-app-binding Specification

## Purpose

将路由从全局命名空间细化为可按应用与 API Key 粒度绑定：应用可设置兜底默认路由链，API Key 可显式覆盖绑定；数据面按「Key 绑定 → 应用默认 → 全局 alias 匹配」三层优先级解析实际生效的路由链，绑定缺省时行为与现状完全一致。

## Requirements

### Requirement: 应用默认路由

系统 SHALL 允许为每个应用（gw_app）设置至多一个默认路由链（`default_route_id`），该路由必须存在且处于启用状态；应用 SHALL 可随时清除默认路由回到未绑定状态。

#### Scenario: 设置应用默认路由
- **WHEN** 管理员为应用设置 `default_route_id` 指向一条存在且启用的路由
- **THEN** 设置成功并热生效（≤5s），该应用后续请求按三层解析使用该链路

#### Scenario: 设置不存在的路由被拒绝
- **WHEN** 管理员为应用设置 `default_route_id` 指向不存在的路由 id
- **THEN** 请求失败并返回 route_not_found 类错误，应用默认路由保持不变

#### Scenario: 清除应用默认路由
- **WHEN** 管理员清除应用的默认路由（置空）
- **THEN** 该应用下所有未单独绑定路由的 API Key 回到全局 alias 匹配行为

### Requirement: API Key 路由覆盖

系统 SHALL 允许为每个 API Key（gw_api_key）设置至多一个路由覆盖（`route_id`），该路由必须存在且处于启用状态；未设置时该 Key 的解析继承其应用的默认路由。API Key 的路由覆盖 SHALL 可独立于应用默认设置与清除。

#### Scenario: Key 绑定优先于应用默认
- **WHEN** 某应用默认路由为链 A，且其下某 API Key 绑定链 B
- **THEN** 该 Key 发起的请求按三层解析使用链 B（优先于链 A）

#### Scenario: 未绑定的 Key 继承应用默认
- **WHEN** 应用默认路由为链 A，其下某 API Key 未绑定路由
- **THEN** 该 Key 的请求在三层解析中使用链 A

### Requirement: 数据面三层解析优先级

数据面每次调用 SHALL 按以下优先级解析实际生效的路由链：API Key 绑定路由 → 应用默认路由 → 全局 alias 匹配 → 返回 model_not_found。解析采用「覆写+兜底」语义：

1. 若存在绑定/默认链且其 alias 等于请求 model，则使用该链；
2. 若存在绑定/默认链但其 alias 不等于请求 model，则先尝试全局 alias 匹配；全局命中则用全局链；
3. 若全局亦未命中且存在绑定/默认链，则使用绑定/默认链兜底（请求的 model 名原样记录日志）；
4. 无任何绑定且全局未命中，返回 model_not_found。

#### Scenario: 绑定链命中请求别名
- **WHEN** Key 绑定链 alias 为 `glm-4-flash`，请求 model 为 `glm-4-flash`
- **THEN** 使用绑定链（即使全局存在同 alias 路由，绑定优先）

#### Scenario: 绑定链与请求别名不一致时回落全局
- **WHEN** Key 绑定链 alias 为 `gpt-4o`，请求 model 为 `glm-4-flash`，且全局存在 `glm-4-flash` 路由
- **THEN** 使用全局 `glm-4-flash` 路由（绑定链仅在请求其自身 alias 或全局无命中时生效）

#### Scenario: 全局未命中时绑定链兜底
- **WHEN** 应用默认链 alias 为 `gpt-4o`，请求 model 为 `unknown-model`，全局不存在该 alias
- **THEN** 使用应用默认链 `gpt-4o` 处理请求，日志记录请求的 model 为 `unknown-model`，实际生效路由为该链

#### Scenario: 无绑定且全局未命中
- **WHEN** 应用与 Key 均未绑定路由，请求 model 在全局路由中不存在
- **THEN** 返回 model_not_found（与现状一致）

#### Scenario: 绑定路由停用或删除时降级
- **WHEN** Key 绑定/应用默认指向的路由被停用或已删除
- **THEN** 该层解析被跳过，降级到下一优先级（不报错）；若最终无可用链则返回 model_not_found

### Requirement: 路由删除清理引用

删除路由时，系统 SHALL 自动将引用该路由的应用默认路由与 API Key 路由覆盖置空，保证不存在悬挂引用。

#### Scenario: 删除路由清理引用
- **WHEN** 管理员删除一条被 2 个应用默认路由和 3 个 API Key 绑定的路由
- **THEN** 这些应用的 `default_route_id` 与这些 Key 的 `route_id` 全部置空，相关缓存失效

### Requirement: 绑定信息回显

应用列表与密钥列表 SHALL 回显路由绑定：应用显示默认路由的 alias 与 name（或 null，语义为未设置）；密钥显示绑定路由的 alias 与 name（或 null，语义为跟随应用）。name 为路由名称，仅用于展示区分，不影响三层解析语义。

#### Scenario: 应用与密钥回显绑定

- **WHEN** 管理面查询应用列表 / 某应用的密钥列表
- **THEN** 响应包含默认路由 alias 与 name（或 null）以及各密钥路由的 alias 与 name（或 null）
