# Spec Delta: admin-api

## Purpose

为路由增加人类可读、可修改的「路由名称 name」，使管理台在多条链路共享同一首模型时仍可区分；alias 语义不变（对外模型名、唯一、创建后不可改、数据面调用身份）。

## MODIFIED Requirements

### Requirement: 路由管理

管理面 SHALL 提供对外别名（路由）CRUD 与整链编辑：候选增删、priority 排序、weight、degraded 标记、max_failover、启停。每条路由 SHALL 支持设置「路由名称 name」（≤64 字符的人类可读显示名）：name SHALL 可修改、不要求唯一、不参与任何调用与解析语义；创建时 name 缺省 SHALL 兜底为 alias；alias 保持唯一且创建后不可修改。路由列表 SHALL 回显 name；keyword 检索 SHALL 覆盖 name/alias/remark。保存后 SHALL 热生效（≤5 秒），`/v1/models` 输出同步反映启用别名（仍以 alias 为准）。

#### Scenario: 整链编辑保存

- **WHEN** 管理员调整别名的候选顺序并保存
- **THEN** 数据面在 5 秒内按新顺序容灾，日志可验证新的尝试链

#### Scenario: 创建路由名称缺省兜底

- **WHEN** 管理员创建路由时未提交 name（或为空白）
- **THEN** 创建成功，name 取 alias 值

#### Scenario: 修改路由名称

- **WHEN** 管理员对既有路由提交新 name
- **THEN** 更新成功且 alias 保持不变，数据面调用行为不受影响（≤5s 缓存刷新）

#### Scenario: 按名称检索

- **WHEN** 管理员以路由名称关键字检索路由列表
- **THEN** 返回 name/alias/remark 任一模糊匹配的路由
