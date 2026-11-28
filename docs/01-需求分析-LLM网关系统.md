# 01 · 需求分析 — zone-llm-gateway（自研 LLM 网关）

| 项 | 值 |
|---|---|
| 文档版本 | v1.0（2026-11-13，设计定稿） |
| 项目 | `zone-llm-gateway`（全栈：Spring Boot 3.5.x 数据面+管理面 · React 控制台） |
| 关联文档 | [`02-总体设计方案.md`](./02-总体设计方案.md) |
| 环境登记 | 总纲第五节 #34：web **5209** / server **8215** / MySQL `zone_llm_gateway` / Redis db4 |
| 状态 | 需求评审通过后进入 M1 开发 |

---

## 1. 项目背景与问题定义

### 1.1 工作区现状痛点（实证）

本工作区内已有 **4+ 个子项目各自直连大模型 API**，同一套"调用 + 容灾 + 流式"能力被重复实现了多次：

| 项目 | 现状 | 自建能力 |
|---|---|---|
| zone-intelligent-cloud | `LlmEndpointLoader` + `LLM_PROVIDERS=zhipu,siliconflow,deepseek,openai` | 自建多厂商模型链、402/429/超时自动切换、短期拉黑、Mock 降级 |
| zone-ai-mistake-assistant | 文本链 zhipu→siliconflow→deepseek（deepseek key 实测 402 余额不足） | 自建厂商顺序容灾 + Spring AI 接入层 |
| zone-meter-hub | demo 桥接 DeepSeek（8890 独立桥接服务） | 自建单厂商代理 |
| zone-travel-buddy | LLM 三档（small/mid/flagship），dev 用 mock | 自建三档模型抽象 |
| zone-knowledge-buddy | 自管 zhipu key（曾只存于 SQLite，靠解密找回） | 自建密钥存储 |

由此产生的系统性问题：

- **P1 重复造轮子**：每个项目都要实现一遍 HTTP 客户端、SSE 流式解析、错误分类重试、厂商容灾，质量参差且无法沉淀。
- **P2 密钥分散**：厂商 key 散落在根 `.env`、子项目 `.env`、甚至 SQLite 表中，泄露面大、轮换困难（总纲第七节的痛点实证）。
- **P3 无统一计量**：没有任何一处能回答"哪个应用、哪个模型、用了多少 token、折合多少钱"。付费模型余额耗尽（402）只能事后发现。
- **P4 无治理手段**：缺应用级限流、配额、调用审计；某项目失控重试会直接放大账单。
- **P5 容灾信息不共享**：A 项目探测到某渠道 429 拉黑，B 项目仍会去撞；健康状态无法全局共享。

### 1.2 项目定位与目标

> **zone-llm-gateway = 工作区统一的大模型接入层**：对下游应用暴露一套 **OpenAI 兼容 API**，对上游屏蔽 zhipu / deepseek / siliconflow / 自定义 OpenAI 兼容端点的差异，集中提供 **鉴权、路由容灾、限流配额、计量统计、可观测** 五类能力，并配套 React 管理控制台。

设计目标（按优先级）：

1. **协议优先**：对外 100% OpenAI 兼容——现有任意 OpenAI SDK 只需改 `base_url` + `api_key` 即可接入，零代码改造。
2. **透传最小干预**：网关不裁剪、不改写业务语义（messages/tools/多模态原样透传），只做"选路 + 治理 + 计量"。
3. **配置驱动**：渠道、模型、路由、配额全部数据化，增删厂商/模型不改 Java 代码。
4. **计量可靠**：每一次调用都可追溯（trace_id）、可计费（token 用量）、可归因（应用/密钥/渠道）。
5. **面隔离**：数据面（`/v1/**`，面向程序）与管理面（`/api/admin/**`，面向人）鉴权体系完全独立。

### 1.3 与 zone-api-gateway 的边界（不重复建设）

| | zone-api-gateway（毕设·已立项） | zone-llm-gateway（本项目） |
|---|---|---|
| 层次 | 通用 HTTP API 网关（Netty 数据面，协议无关转发） | **LLM 专用网关**（SSE 流式、token 计量、模型路由） |
| 关注点 | 路由规则/插件/协议转发等"网络层"治理 | 模型目录、容灾语义（402=余额不足应切渠道）、token 配额、成本统计等"AI 层"治理 |
| 关系 | 互不依赖；未来可探索 llm-gateway 作为 api-gateway 的上游服务之一 | — |

## 2. 术语表

| 术语 | 定义 |
|---|---|
| 数据面 | 面向下游程序的转发服务，OpenAI 兼容端点，端口 8215 路径 `/v1/**` |
| 管理面 | 面向管理员的 REST API，端口 8215 路径 `/api/admin/**`，JWT 鉴权 |
| 应用（App） | 接入网关的下游应用/子项目，是配额与限流的归属单位 |
| API Key | 网关颁发给应用的调用凭证，格式 `sk-llm-<32hex>`，库中只存哈希 |
| 渠道（Channel） | 一个上游 LLM 服务实例（厂商 + base_url + 凭据），如 `zhipu-官方` |
| 模型（Model） | 渠道下的一个可调用模型，含能力标签与单价 |
| 路由（Route） | 对外模型别名 → 有序候选目标（渠道×模型）列表，即容灾链 |
| 容灾链 | 路由的候选目标按 priority 顺序尝试，失败自动切下一个 |
| 拉黑 | 渠道连续失败后短时间（默认 60s）不再被选中，TTL 存 Redis |
| 用量（Usage） | prompt_tokens / completion_tokens / total_tokens 三元组 |

## 3. 用户与角色

| 角色 | 说明 | 触点 |
|---|---|---|
| 平台管理员 | 工作区维护者（本人），管理应用/密钥/渠道/模型/路由/配额，查看统计 | React 控制台（web:5209） |
| 应用开发者 | 子项目的 agent/开发者，持 `sk-llm-*` 调用数据面 | OpenAI 兼容 API（server:8215 `/v1/**`） |
| 终端用户 | 各子项目的最终用户，**不直接感知网关**（间接经各应用调用） | 无 |

## 4. 典型业务场景与用例

### UC-1 应用接入（核心正向流程）

管理员在控制台创建应用「zone-ai-mistake-assistant」→ 签发 API Key（仅一次明文展示）→ 应用方把 `base_url=http://localhost:8215/v1`、`api_key=sk-llm-xxx` 写入自身配置 → 调用 `POST /v1/chat/completions` 成功。
**验收要点**：官方 `openai-python` / `openai-node` SDK 不改任何代码、仅换 base_url 可直接跑通；管理台能看到该次调用日志与 token 计量。

### UC-2 渠道容灾切换（核心韧性流程）

应用请求路由 `glm-4-flash`，候选链 [zhipu P0 → siliconflow P1 → deepseek P2]：
zhipu 返回 429（限流）→ 网关把 zhipu-渠道写入 Redis 黑名单（TTL 60s）→ 自动改调 siliconflow → 成功返回；响应头 `X-Gw-Channel: siliconflow-01` 标记实际渠道；请求日志记录"切换了 1 次"。
**验收要点**：401/402/403/429/5xx/超时/连接失败均触发切换；400（客户端参数错误）不切换、直接返回；黑名单期内请求直接走 P1；TTL 过期后半开恢复。

### UC-3 配额管控

应用「demo-app」配置月配额 1,000,000 tokens → Redis 实时累计 → 达到 100% 后该应用所有请求返回 429（OpenAI 风格错误体，message 注明 quota exhausted）→ 控制台应用列表出现红色配额条，可手动提升配额或临时解封。
**验收要点**：流式与非流式都计量；计数在 Redis 重启后可由 MySQL checkpoint 恢复；日配额与月配额独立生效。

### UC-4 用量统计分析

管理员打开「用量统计」页：按日 token 消耗曲线（按应用/模型堆叠）、渠道成功率、平均/95 分位延迟、成本估算表（单价可配）、模型调用分布饼图。
**验收要点**：数据来自请求日志的日聚合表，图表秒开；成本 = tokens × 模型单价（元/百万 tokens）。

### UC-5 渠道运维

管理员新增「DeepSeek-官方」渠道（凭据引用根 `.env` 的 `DEEPSEEK_API_KEY`，选择 ENV_REF 模式）→ 登记其模型 deepseek-chat（挂到路由 deepseek-chat 的 P0）→ 一键「健康探测」显示在线/离线 → 需要停用时一键禁用（存量路由自动跳过）。

### UC-6 密钥轮换（应急流程）

某应用密钥疑似泄露 → 管理员在控制台「禁用」旧 Key（**即时生效**，下次请求 401）→ 「签发新 Key」→ 应用方替换。全程有审计日志。

## 5. 功能需求清单

> 优先级：P0 = M1/M2 必须；P1 = M3 必须；P2 = 远期可选。FR 编号贯穿设计与验收。

| 编号 | 需求 | 优先级 | 需求描述 | 验收要点 |
|---|---|---|---|---|
| FR-01 | OpenAI 兼容对话端点 | P0 | `POST /v1/chat/completions`，支持 `stream=true/false`；请求体字段（messages/model/temperature/top_p/max_tokens/tools/tool_choice/response_format/stream_options…）原样透传给上游 | 官方 OpenAI SDK 直连可用；流式返回 `data: {chunk}` 与 `data: [DONE]` 帧格式正确 |
| FR-02 | 模型列表端点 | P0 | `GET /v1/models`、`GET /v1/models/{model}`，返回**对外路由别名**清单（不暴露上游细节） | SDK 的 `client.models.list()` 可用 |
| FR-03 | 数据面鉴权 | P0 | `Authorization: Bearer sk-llm-*`；Key 校验（哈希比对）+ 应用状态 + Key 有效期/启停校验；失败返回 OpenAI 风格 401 | 禁用 Key 即时生效（≤1s，无缓存残留）；日志记录 401 来源 |
| FR-04 | 应用与密钥管理 | P0 | 管理面：应用 CRUD（名称/备注/状态）；密钥签发/启停/删除/备注；明文 Key 仅签发时返回一次，库中只存 SHA-256+salt | 列表可见 Key 前缀（前 12 位）+ 后四位；重签不影响旧 Key 直至禁用 |
| FR-05 | 渠道管理 | P0 | 渠道 CRUD：名称、provider 类型（zhipu/deepseek/siliconflow/openai-compat/mock）、base_url、凭据模式（**ENV_REF**=引用环境变量名 / **ENCRYPTED**=AES-GCM 密文列）、启停 | mock 渠道可零凭据创建；ENV_REF 渠道启动时若变量缺失，渠道标"待配置"而非启动失败 |
| FR-06 | 模型管理 | P0 | 渠道下登记模型：上游模型名、能力（chat/vision/embedding）、上下文长度、单价（输入/输出，元/百万 tokens，用于成本估算）、启停 | 单价变更后统计按新价计算**存量日志保留当时单价快照** |
| FR-07 | 路由管理 | P0 | 对外模型别名 → 有序候选（渠道×上游模型×priority×weight），支持增删/排序/启停；同名候选按权重分流（同优先级负载均衡） | 修改路由即时生效（配置热更新，≤5s）；路由列表即 `/v1/models` 输出 |
| FR-08 | 容灾切换 | P0 | 按 priority 顺序尝试；可重试错误（401/402/403/429/5xx/超时/连接失败）自动切下一个候选；不可重试错误（400/413/422 客户端语义）直接返回；失败渠道短 TTL 拉黑；单请求最大切换次数可配（默认 3） | 注入故障（mock 渠道或真实 429）时自动切换成功；日志含切换链路 |
| FR-09 | 流式转发 | P0 | SSE 逐帧透传，**不整包缓冲**；统计首 token 延迟（TTFT）、总时长；透传上游 usage（最后帧或 stream_options.include_usage）；客户端断连→取消上游请求 | 网关附加 TTFT 延迟 p99 < 30ms；客户端 Ctrl-C 后上游连接在 1s 内取消 |
| FR-10 | 请求日志 | P0 | 全量落库：trace_id、应用、Key、对外模型、实际渠道+上游模型、状态、错误码、prompt/completion/total tokens、TTFT、总延迟、重试次数、请求摘要（messages 截断脱敏存储，可配开关） | 控制台按应用/模型/渠道/状态/时间过滤；单条可展开查看摘要 |
| FR-11 | 用量统计与成本估算 | P0 | 日聚合表（应用×模型×渠道×日：请求数、成功数、token 三元组、成本、平均延迟）；控制台图表展示 | 聚合任务每日凌晨跑批 + 实时增量；图表与日志明细数字一致 |
| FR-12 | 管理面 API + 审计 | P0 | `/api/admin/**` 全部资源 CRUD + JWT 登录（管理员账号）；**写操作**记审计日志（操作者/IP/对象/前后快照） | 未带 token 访问 401；审计可在控制台查询 |
| FR-13 | 管理控制台 | P0 | React 单页控制台：登录、总览 Dashboard、应用与密钥、渠道与模型、路由、调用日志、用量统计、审计日志（页面明细见设计方案 §11） | Element 一致的交互规范；核心页面 5209 端口 Vite dev 可用 |
| FR-14 | 限流 | P1 | 应用维度：QPM（Redis 固定窗口分钟计数）、并发数（本地信号量）、超限返回 429（含 retry-after 提示）；默认 QPM 60 / 并发 10，应用可单独覆盖 | 压测注入超限流量可观测 429；Redis 不可用时降级为本地限流并告警日志 |
| FR-15 | 配额 | P1 | 应用维度日/月 token 配额；Redis 实时累计（INCRBY tokens）+ 定时任务落 MySQL checkpoint（重启恢复）；超配额 429 且 message 注明类型 | 配额耗尽→429；提升配额即时恢复；月配额跨月自动重置 |
| FR-16 | 渠道健康探测 | P1 | 失败率滑动窗口统计 → 自动拉黑；管理员手动「探测」按钮（轻量请求 max_tokens=1）；渠道健康状态面板（在线/拉黑/禁用/待配置） | 拉黑渠道在面板可见剩余 TTL；恢复后半开探测成功即回正常池 |
| FR-17 | Mock 渠道 | P1 | 内置 provider=mock：按渠道配置模拟流式输出（分块间隔、总 token 数）、故障注入（失败率/返回错误码）；用于容灾演示、联调与压测，**不消耗真实额度** | 配置失败率 100% 的 mock 渠道即可稳定复现 FR-08 |
| FR-18 | 响应缓存 | P2 | 相同（app+model+messages+params）精确匹配缓存非流式响应，TTL 可配，按应用开关；命中响应头 `X-Gw-Cache: hit` | 默认关闭；开启后命中不产生上游调用与 token 计量 |
| FR-19 | 内容审计 | P2 | 敏感词命中检测（请求侧），命中仅审计告警不阻断（v1 不做阻断） | — |
| FR-20 | Embeddings 端点 | P2 | `POST /v1/embeddings` 转发（zhipu embedding-3 / siliconflow bge 系列） | — |

## 6. 非功能需求

| 编号 | 类别 | 指标 / 约束 |
|---|---|---|
| NFR-01 | 性能-延迟 | 非流式：网关附加延迟（不含上游生成时间）p99 ≤ 30ms；流式：首帧透传附加延迟 p99 ≤ 30ms |
| NFR-02 | 性能-并发 | 单实例 ≥ 200 并发 SSE 长连接（虚拟线程承载），流式吞吐不劣于直连（逐帧透传不缓冲） |
| NFR-03 | 可用性 | 网关自身无状态（状态全在 MySQL/Redis），可水平扩展；任一上游渠道故障不拖垮网关（超时熔断 + 线程隔离） |
| NFR-04 | 安全 | 数据面 Key 只存哈希；渠道凭据 ENV_REF 优先、密文用 AES-256-GCM；管理面 JWT + 写操作审计；CORS 白名单；日志中 messages 摘要脱敏（手机号/邮箱 pattern）可配 |
| NFR-05 | 一致性 | 计量允许 ±10% 估算误差（仅当上游缺 usage 字段时估算并标记 `estimated=true`）；配额计数 Redis 与 MySQL 每分钟对账，偏差以 MySQL checkpoint 兜底 |
| NFR-06 | 可维护性 | 新增一个 OpenAI 兼容厂商 = 1 个适配类 + 1 行渠道登记（零路由代码改动）；所有治理参数（超时/重试/拉黑 TTL/限流默认值）集中在配置 |
| NFR-07 | 可观测 | 全链路 trace_id（网关生成 ULID，请求头 `X-Gw-Trace-Id` 返回并写入日志 MDC）；错误响应体携带 trace_id 便于对账 |
| NFR-08 | 兼容性 | OpenAI API 语义兼容（错误码、SSE 帧格式、usage 字段）；zhipu 私有差异在适配层内消化，不泄漏给下游 |
| NFR-09 | 数据容量 | request_log 保留 90 天（可配），超期清理；日聚合表永久保留；日志表写入为异步批量，不阻塞请求线程 |
| NFR-10 | 工程规范 | 遵守总纲：JDK 21 / SB 3.5.x / **fastjson2 禁 jackson** / MyBatis-Plus / 端口 5209+8215 / MySQL `zone_llm_gateway` / Redis db4 / key 只读根 `.env` |

## 7. 接口需求（对外协议约定）

### 7.1 数据面（OpenAI 兼容）

```
POST /v1/chat/completions        # 对话，stream=true/false
GET  /v1/models                  # 对外模型别名清单
GET  /v1/models/{model}          # 单个模型详情
```

鉴权：`Authorization: Bearer sk-llm-xxxxxxxx...`（应用密钥）。

请求示例（下游视角，与直连 OpenAI 无差别）：

```json
{
  "model": "glm-4-flash",
  "messages": [{"role": "user", "content": "你好"}],
  "stream": true,
  "stream_options": {"include_usage": true}
}
```

流式响应帧（网关透传上游 chunk，并保证帧格式合规）：

```
data: {"id":"chatcmpl-...","choices":[{"delta":{"content":"你"}}],...}
data: {"id":"chatcmpl-...","choices":[],"usage":{"prompt_tokens":11,"completion_tokens":9,"total_tokens":20}}
data: [DONE]
```

非流式响应：OpenAI ChatCompletion 结构 + 网关附加头 `X-Gw-Trace-Id` / `X-Gw-Channel`（实际渠道名）/ `X-Gw-Retried`（切换次数）。

### 7.2 统一错误体（OpenAI 风格）

```json
{
  "error": {
    "message": "Insufficient balance (channel: deepseek-official), failover exhausted after 3 candidates",
    "type": "gateway_error",
    "code": "all_channels_failed",
    "trace_id": "01JD8..."
  }
}
```

| HTTP | code | 场景 |
|---|---|---|
| 401 | `invalid_api_key` | Key 不存在/禁用/过期 |
| 403 | `quota_exceeded` / `app_disabled` | 配额耗尽 / 应用停用 |
| 429 | `rate_limit_exceeded` / `all_channels_rate_limited` | 限流命中 / 全链路 429 |
| 400 | `invalid_request_error` | 客户端参数错误（透传上游 400 语义，不切渠道） |
| 502/504 | `all_channels_failed` / `upstream_timeout` | 容灾穷尽 / 超时 |
| 500 | `internal_error` | 网关内部错误 |

### 7.3 管理面（摘要，明细见设计方案 §9）

`/api/admin/auth/login`、`/api/admin/apps`、`/api/admin/keys`、`/api/admin/channels`、`/api/admin/models`、`/api/admin/routes`、`/api/admin/logs`、`/api/admin/stats`、`/api/admin/audit`；全部 JWT 保护，写操作入审计。

## 8. 数据需求

**请求日志（明细）关键字段**：trace_id、时间、app_id、api_key_id、对外 model、route_id、channel_id、上游 model、HTTP 状态、网关错误码、prompt/completion/total tokens、estimated 标记、TTFT ms、总延迟 ms、重试次数、尝试渠道链（JSON）、请求摘要（脱敏截断 2KB）、IP。

**统计维度**：应用 × 模型 × 渠道 × 日（请求数、成功率、token、成本、TTFT/延迟分位）；月度汇总支持同环比。

**保留策略**：明细 90 天（清理任务），日聚合永久；审计日志 1 年。

## 9. 约束与假设

| 类别 | 约束 |
|---|---|
| 运行环境 | 总纲第二节：macOS + JDK 21 + Maven 3.9.10 + MySQL 8.4.5（共享实例）+ Redis 8.8.0（共享实例，无密码仅本机） |
| 端口 | web **5209** / server **8215**（数据面 `/v1` + 管理面 `/api/admin` 同端口路径隔离；如未来拆分管理面，按总纲 4.3 双重检查另申请） |
| 存储 | MySQL 库 `zone_llm_gateway`（M1 建库建表）；Redis **db4**（db1/db2/db3 已被 convoy/api-gateway/mistake 占用），key 统一前缀 `lg:` |
| 凭据 | 复用根 `.env`：`ZHIPU_API_KEY/_BASE_URL/_MODELS`、`SILICONFLOW_*`、`DEEPSEEK_*`（deepseek 余额不足仅作容灾末端与 mock 演示）；**不新增厂商密钥**，新厂商走控制台 ENCRYPTED 模式录入 |
| 编码规范 | 总纲 9.1：JSON 统一 fastjson2，禁 jackson；Spring Boot 3.5.x 锁定 |
| 假设 A1 | 主力上游（zhipu/deepseek/siliconflow）均提供 OpenAI 兼容 HTTP 端点（zhipu 兼容模式），适配层只需处理参数/usage 差异 |
| 假设 A2 | 工作区为单机部署场景，"分布式"仅体现在 Redis 共享计数的设计冗余度上，不引入注册中心/消息队列 |
| 假设 A3 | 下游应用可接受"模型别名"间接层（`glm-4-flash` 等名字不变，背后渠道可换） |

## 10. 范围边界（非目标）

- **不做**：模型推理/训练/微调；Prompt 工程编排（Agent 框架、RAG 编排属于各应用自身）；真实计费扣款（只计量估算成本）；多租户组织体系（只有应用一层）；文件/音频 API；管理台多管理员体系（单管理员 + JWT）。
- **延后**：向量库集成（Qdrant 若 M2+ 需要再按总纲双重检查登记 6333——注意 mistake-assistant 的 `mistake-qdrant` 容器已占 6333，届时必须换端口）；内容阻断式审核；告警外发（邮件/webhook）。

## 11. 里程碑规划与验收

| 里程碑 | 内容 | 验收标准（可演示） |
|---|---|---|
| **M1 数据面 MVP** | 建库建表；鉴权；`/v1/chat/completions`（流式+非流式）+ `/v1/models`；渠道/模型/路由（管理面最小 CRUD 或 SQL 初始化）；容灾切换+拉黑；请求日志；trace_id | ① openai SDK 换 base_url 直连调用 zhipu 成功（流式与非流式）；② mock 主渠道注入 500 自动切 zhipu 成功；③ 日志表可查全字段 |
| **M2 管理面 + 控制台** | admin API 全量；React 控制台（应用/密钥/渠道/模型/路由/日志/总览） | 全部 FR-04~07/10/12/13 验收点通过；浏览器逐页走查 |
| **M3 治理与统计** | 限流、配额、健康探测、mock 故障注入完善、用量统计与成本图表、审计日志 | FR-08/14/15/16/17/11 验收点通过；k6 压测 200 并发 SSE 达 NFR-01/02 |
| **M4 增强（可选）** | 响应缓存、内容审计、告警通知、多 key 轮换 | 按需立项 |

## 12. 风险识别

| # | 风险 | 影响 | 对策 |
|---|---|---|---|
| R1 | 上游 SSE 实现差异（zhipu 帧/usage 字段细节） | 流式解析错误、计量缺失 | 适配层单点归一化 + 真实上游联调用例；usage 缺失走估算并标记 estimated |
| R2 | 客户端断连后上游未取消 | token 白烧 | WebClient 订阅 dispose + 连接关闭钩子；FR-09 验收点专项测试 |
| R3 | request_log 写入放大（高频流式） | DB 压力 | 异步批量落库（内存缓冲 100 条/1s 微批）；明细节流开关 |
| R4 | Redis 故障 | 限流/配额失效 | 降级本地限流（单机语义弱化）+ 拒绝写模式告警；配额以 MySQL checkpoint 兜底恢复 |
| R5 | 深夜余额耗尽（402）无人发现 | 服务中断 | 容灾链自动切换 + 渠道健康面板 + （M4）告警通知；deepseek 默认只挂容灾末端 |
| R6 | 密钥泄露 | 账单风险 | Key 哈希存储 + 即时禁用（UC-6）；审计日志追溯；凭据 AES-GCM |
| R7 | 端口/资源冲突 | 违反总纲 | 5209/8215 已双重检查登记；新增中间件前先查第五节总表 |
