# admin-api Specification

## Purpose

为管理控制台提供 REST 后端：JWT 认证、应用/密钥/渠道/模型/路由资源管理、日志检索、统计与导出、实时监控、Playground 对话调试与接入代码生成，全部写操作带审计。

## Requirements

### Requirement: 管理面认证

管理面 SHALL 提供 `POST /api/admin/v1/auth/login`（用户名+密码），经二方包 `ZoneTokenService` 签发会话令牌 `Zone-Auth-Token`（Redis 存储，默认 2 小时过期），全部管理端点 MUST 校验该令牌（请求头 `Zone-Auth-Token`），缺失/无效/过期返回 401（ZoneResult `BIZ-4002`）。连续 5 次登录失败 SHALL 锁定该来源 10 分钟（既有语义保持）。登录态 SHALL 服务端可吊销：`POST /auth/logout` SHALL 吊销当前令牌；管理员被禁用或口令变更后其全部在线会话 SHALL 即时强制下线（revokeUserTokens）。自研 JWT SHALL 退役，不再作为管理面凭证。当前登录者信息 SHALL 经 `ZoneSecurityContext` 提供（uid/username 语义与既有审计/接口一致）。

#### Scenario: 登录与访问控制

- **WHEN** 正确凭据登录后携带 Zone-Auth-Token 调用任意管理端点
- **THEN** 正常放行；未携带、携带过期或已被吊销的令牌时返回 401

#### Scenario: 暴力破解锁定

- **WHEN** 同一来源连续 5 次登录失败
- **THEN** 10 分钟内即使密码正确也拒绝登录并提示锁定剩余时间（语义与切换前一致）

#### Scenario: 登出即时吊销

- **WHEN** 已登录管理员调用 `POST /auth/logout` 后再以原令牌访问任意管理端点
- **THEN** 原令牌立即失效（401），无需等待 TTL 过期

#### Scenario: 禁用强制下线

- **WHEN** 管理员处于在线会话期间被禁用（或口令变更）
- **THEN** 其全部在线令牌被服务端吊销，后续请求立即 401（强制下线）

### Requirement: 应用与密钥管理

管理面 SHALL 提供应用 CRUD（名称/备注/启停/QPM/并发/日/月配额）与密钥管理：签发时返回一次明文 `sk-llm-*`，列表与详情只展示前缀（前 12 位）与后四位；支持启用/禁用/删除；禁用 SHALL 即时生效（数据面 ≤1 秒生效）。

#### Scenario: 签发与一次性明文

- **WHEN** 管理员为应用签发新密钥
- **THEN** 响应返回完整明文一次，后续任何接口再查询该密钥均只返回掩码前缀

#### Scenario: 密钥轮换

- **WHEN** 管理员禁用旧密钥并签发新密钥
- **THEN** 旧密钥的下一个数据面请求即 401，新密钥可正常调用

### Requirement: 渠道与模型管理

管理面 SHALL 提供渠道 CRUD（provider/base_url/凭据模式/超时/extra 配置）、启停、克隆（复制除凭据引用外的全部配置为新渠道）、单个与批量健康探测；渠道下模型 CRUD（上游模型名/能力/上下文长度/输入输出单价/启停）。凭据 MUST 满足：ENV_REF 模式仅存环境变量名；ENCRYPTED 模式密文入库且任何接口 MUST NOT 回读明文。

#### Scenario: ENV_REF 渠道创建

- **WHEN** 管理员创建渠道并选择凭据引用 `ZHIPU_API_KEY`
- **THEN** 库中只存变量名，运行时从进程环境解引用；变量缺失时渠道显示"待配置"且不参与路由

#### Scenario: 渠道克隆

- **WHEN** 管理员对某渠道执行"克隆"
- **THEN** 生成一条新渠道记录（名称自动加后缀、状态停用），除凭据引用可按需重填外其余配置与源渠道一致

#### Scenario: 明文永不回读

- **WHEN** 管理员查看任意 ENCRYPTED 凭据渠道的详情
- **THEN** 接口只返回"已加密"状态与掩码，无任何途径取得明文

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
### Requirement: 日志检索与详情

管理面 SHALL 提供请求日志分页检索（应用/别名/渠道/状态/时间范围/trace_id 过滤）与单条详情（含 attempts 时间线、usage、错误归因）；详情 SHALL 提供按本次请求还原的 cURL 命令（密钥掩码显示，复制时可选还原仅对管理员明示）。

#### Scenario: 按失败归因检索

- **WHEN** 管理员在日志页筛选"全渠道失败"并点开一条记录
- **THEN** 详情展示每跳候选的渠道、错误码与耗时时间线，可复制 cURL 重放

### Requirement: 统计报表与导出

管理面 SHALL 提供统计接口：总览（今日请求/成功/ token/成本）、趋势（N 天曲线）、按应用/模型/渠道分布、成本报表（含单价快照说明），并支持将成本报表导出为 CSV 下载。

#### Scenario: 成本报表导出

- **WHEN** 管理员在统计页选择月份并点击"导出 CSV"
- **THEN** 浏览器下载包含应用/别名/渠道/请求/token/成本列的 CSV 文件，数字与页面报表一致

### Requirement: 实时监控接口

管理面 SHALL 提供实时监控快照接口（5 秒粒度）：当前 QPS、并发数、活跃 SSE 连接数、各渠道状态灯（在线/拉黑含剩余 TTL/禁用/待配置）、最近 5 分钟错误率。

#### Scenario: 大盘轮询

- **WHEN** 控制台监控大盘每 5 秒拉取快照
- **THEN** 页面实时呈现 QPS/连接数曲线与渠道状态灯变化（如某渠道被拉黑后状态灯转为红色并显示剩余秒数）

### Requirement: Playground 对话调试

管理面 SHALL 提供 Playground 后端：管理员选择对外别名、输入消息与采样参数，以流式返回模型输出，并附带元数据（命中的渠道、TTFT、token 用量、切换链）。Playground MUST 复用数据面同一条调用管道（相同的路由/容灾/计量语义），其调用 SHALL 计入统计并以"Playground"应用归属展示。

#### Scenario: Playground 流式对话

- **WHEN** 管理员在 Playground 选择别名发送消息
- **THEN** 页面逐字流式渲染回复，结束后展示本次命中渠道、TTFT、tokens 与是否发生容灾切换

#### Scenario: Playground 归因

- **WHEN** Playground 发起调用成功
- **THEN** 调用日志归属"Playground"应用可被检索，计入当日用量统计

### Requirement: 接入代码生成

管理面 SHALL 为每个应用生成接入示例：curl / Python(openai SDK) / Node(openai SDK) 三语言片段，包含网关 base_url 与该应用的密钥（掩码可切换显示），支持一键复制。

#### Scenario: 生成接入片段

- **WHEN** 管理员打开应用详情的"接入示例"
- **THEN** 展示三种语言的可运行代码片段（base_url 指向网关数据面），复制后替换真实密钥即可直连调用成功
