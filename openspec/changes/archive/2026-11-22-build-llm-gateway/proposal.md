# Proposal · build-llm-gateway

## Why

工作区 4+ 个子项目各自直连 LLM API，重复实现调用/容灾/流式逻辑，密钥分散、无统一计量与治理（基线 docs/01 §1 痛点 P1–P5）。需求分析与总体设计已定稿（docs/01、docs/02，FR-01~20），本次变更将其**全量落地为可运行系统**，并按用户要求**扩充功能面**（Playground 调试台、实时监控、告警中心、成本报表等 7 项新增能力），前端采用"原型先行 → 1:1 还原"流程保证交付质量。

## What Changes

**全栈绿地建设**（项目当前仅有文档，无代码）：

- **后端全链路**（`server/` Maven 多模块，端口 8215）：MySQL `zone_llm_gateway` 建库建表（11 表）+ 种子数据；gateway-common/dao/upstream/core/admin/proxy/bootstrap 七模块；渠道凭据 ENV_REF 读根 `.env`（ZHIPU/SILICONFLOW/DEEPSEEK 三家 + mock）；OpenAI 兼容 `/v1/chat/completions`（SSE 字节级透传 + 旁路计量）与 `/v1/models`；路由容灾状态机（401/402/403/429/5xx/超时自动切换 + Redis 拉黑 TTL + 半开恢复）；限流（QPM/并发）与配额（日/月 token，Redis db4 + MySQL checkpoint）；异步微批计量落库与日聚合；管理面 `/api/admin/**` JWT + 审计 AOP。
- **需求扩充（本次新增 7 项功能，编号接续 docs/01）**：
  - FR-21 **Playground 调试台**：控制台内置对话测试（选别名/调参/流式渲染），展示命中渠道、TTFT、token 与切换链路；
  - FR-22 **实时监控大盘**：QPS/并发/SSE 连接数/渠道状态灯，5s 轮询接口；
  - FR-23 **告警中心**：渠道连续失败、402 余额耗尽、配额用量 ≥80%、错误率阈值四类规则 → 站内通知中心（红点 + 列表 + 已读）；
  - FR-24 **成本报表与导出**：按应用/渠道/模型多维成本汇总 + CSV 导出；
  - FR-25 **渠道克隆与批量探测**：一键复制渠道配置、批量健康探测；
  - FR-26 **调用日志增强**：attempts 时间线、请求/响应查看器、失败原因归因、复制 cURL；
  - FR-27 **接入代码生成**：应用详情页生成 curl / Python / Node 三语言接入示例。
- **原型先行**（`prototype/`：index.html + pages/*.html，Tailwind CDN + 自定义主题令牌）：9 个页面完整高保真原型，定义配色/字体/组件/交互/动画规范（暗色"AI 运营控制台"主题，详见 design.md）。
- **前端 1:1 还原**（`web/` React 18 + TS + Vite + antd 5 + ECharts + Zustand，端口 5209）：按原型逐页还原结构与视觉，交互与动画一致，浏览器逐页截图对照验收。
- **全量化测试**：单元（路由选择/容灾分类/Lua 限流/加解密/脱敏）+ 适配层样本回放 + 集成（mock 渠道全链路：鉴权→限流→配额→容灾注入→落库）+ 真实上游端到端（max_tokens=1 控成本）+ k6 压测（200 并发 SSE，NFR-01/02）+ 控制台截图走查；全部通过为完成定义（DoD）。

## Capabilities

### New Capabilities

- `data-plane`: OpenAI 兼容数据面 —— 应用密钥鉴权、chat/completions（流式/非流式）、models 端点、SSE 透传与断连取消、统一 OpenAI 风格错误体、trace 附加头（FR-01~03/09、NFR-01/02/07/08）。
- `llm-routing`: 渠道模型路由与容灾 —— 渠道/模型/路由配置模型、候选选择（priority+weight）、错误分类切换、拉黑与恢复、健康探测、mock 故障注入渠道（FR-05~08/16/17、FR-25）。
- `usage-governance`: 用量治理 —— QPM/并发限流、日/月 token 配额与 checkpoint、请求日志与计量估算、日聚合与成本估算、管理面审计、告警规则与通知（FR-10/11/14/15/23/24）。
- `admin-api`: 管理面 REST —— JWT 认证、应用/密钥/渠道/模型/路由 CRUD、日志检索、统计与导出、实时监控、Playground 后端、接入代码生成（FR-04/12/21~22/24/26/27）。
- `console-ui`: 管理控制台 —— 原型先行与 1:1 还原约定、主题设计系统（暗色 AI 运营控制台）、9 页面清单、交互与动画规范（FR-13/21~27 的前端面）。

### Modified Capabilities

（无——项目绿地，尚无既有规格。）

## Impact

- **新增代码**：`server/`（7 Maven 模块）、`web/`（React 工程）、`prototype/`（静态高保真原型）、`scripts/`（start.sh、e2e.sh、k6 脚本）、`gateway-dao/src/main/resources/sql/schema.sql`。
- **存储**：共享 MySQL 新建库 `zone_llm_gateway`（M1 执行建库建表并回填总纲）；Redis db4（key 前缀 `lg:`）。
- **依赖**：fastjson2 + fastjson2-extension-spring6（禁 jackson）、MyBatis-Plus SB3 starter、jjwt 0.12、reactor-netty（WebClient，随 spring-web）；前端 pnpm + React 18 技术栈。无新增厂商密钥、无新增监听端口（复用已登记 5209/8215）、无新增 Docker 容器/中间件。
- **外部系统**：调用根 `.env` 三家上游（zhipu/siliconflow/deepseek，deepseek 余额不足仅作容灾末端）；不改任何兄弟项目。
- **总纲义务**：交付时回填第五节 #34 备注、第六节（如启用 `LLM_GW_MASTER_KEY`/`LLM_GW_JWT_SECRET` 槽位需先加根 `.env`）、第十节变更记录。
