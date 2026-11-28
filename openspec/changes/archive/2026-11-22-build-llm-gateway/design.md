# Design · build-llm-gateway

## Context

绿地全栈建设，技术架构与数据模型基线已在 docs/02-总体设计方案.md 定稿（§3 IO 模型决策、§4 七模块结构、§5 十一表 DDL 概要、§7 核心流程、§8 安全设计）。本次变更在该基线上全量实现，并扩充 7 项能力（FR-21~27，见 proposal）。本文只记录基线之外的**增量设计决策**与**原型设计系统**，不重复基线内容。

## Goals / Non-Goals

**Goals:**
- 交付可运行的端到端系统：数据面、管理面、控制台、原型、测试五件套
- FR-21~27 增量能力有明确的后端实现方式与前端交互形态
- 前端以设计令牌体系保证"原型 → React"1:1 可验收
- 全量化测试：每个规格 Scenario 至少映射到一个自动化或走查验证项

**Non-Goals:**
- 不做分布式扩展、多管理员、真实计费扣款、内容阻断审核、embeddings 端点（FR-20 等仍延后）
- 不引入 Prometheus/Grafana、消息队列、注册中心、Qdrant（6333/6334 已被占用且无需求）

## Decisions

### D1 · Playground 复用数据面管道：进程内直调，不做 HTTP 自环

Playground 后端在网关进程内构造与数据面相同的调用上下文（鉴权语义以"内部虚拟应用"承载），直接调用数据面的转发管线，而非向自身 `/v1` 发起 HTTP 请求。
- **理由**：避免自环依赖端口就绪时序、无谓的连接开销；保证 Playground 与真实调用共享完全一致的路由/容灾/计量代码路径。
- **备选**：loopback HTTP 自调用——被否（时序脆弱、延迟虚高）。
- **落地**：初始化种子数据内置"Playground"应用 + 服务端持有的内部密钥（仅存内存/配置，不展示）；其调用在计量层归属该应用，统计页可见。

### D2 · 实时监控：进程内滑动窗口计数器 + 快照接口

QPS/并发/活跃 SSE 连接数用 JVM 内原子计数器 + 1s 粒度环形窗口（最近 60s）维护，管理面 `/api/admin/monitor/snapshot` 每次返回当前窗口聚合；渠道状态灯实时读 ConfigCache + Redis 黑名单 TTL。
- **备选**：Micrometer + Prometheus——被否（单机场景引入两个新组件违反"不新增中间件"精神，控制台无法直接画图）。

### D3 · 告警：规则评估器 + 第 12 张表 `gw_notification`

基线 11 表之外新增通知表：

```sql
CREATE TABLE gw_notification (
  id BIGINT PK, level VARCHAR(8),        -- info/warning/critical
  type VARCHAR(32),                      -- channel_fail/balance_exhausted/quota_usage/high_error_rate
  title VARCHAR(128), content VARCHAR(512),
  resource_type VARCHAR(32) NULL, resource_id VARCHAR(32) NULL,
  read_status TINYINT DEFAULT 0, created_at DATETIME, read_at DATETIME NULL, IDX(read_status, created_at)
);
```

规则评估器每 30 秒运行一次，四类规则（渠道连续失败率、402 长拉黑、配额用量 ≥80%、5 分钟错误率超阈值）各自带去重窗口（同对象 10 分钟内不重复告警）。
- **备选**：复用审计表——被否（读写模式与保留期不同）。

### D4 · CSV 导出与 cURL 还原

- 成本报表导出：管理面接口直接以 `text/csv` 流式写出（UTF-8 BOM 便于 Excel 中文），不引入 POI。
- 日志详情 cURL：由请求摘要还原"语义重放"版本（长消息以 `…(truncated)` 标注），密钥显示为掩码；管理台明示"重放需替换真实密钥"。**不存完整原始请求体**（避免 2KB 摘要策略被绕过膨胀存储）。

### D5 · 前端工程与主题实现

- 技术栈：React 18 + TypeScript + Vite + antd 5（darkAlgorithm）+ @ant-design/icons + echarts-for-react + Zustand + axios + react-router。
- **主题对齐策略**：原型令牌（见 D6）以 CSS variables 注入 `:root`，antd 通过 `theme.darkAuthentic` + `token` 映射同值；ECharts 主题注册同一色板。React 内**禁止散落硬编码色值**，一律引用 tokens.css。
- 动效全部用 CSS keyframes/transition（不引 framer-motion，减少依赖面），关键帧名与原型一致（fade-up / count-up / pulse-dot / typing-caret / skeleton-shimmer）。
- 目录：`web/src/{api/,pages/,components/,stores/,router/,styles/}`；页面文件与原型页面一一对应命名。

### D6 · 原型设计系统「Aurora NOC」（暗色 AI 运营控制台）

原型与 React 共用的设计令牌（唯一视觉依据，随 prototype/index.html 内联定义）：

| 令牌 | 值 | 用途 |
|---|---|---|
| `--bg-deep` | `#0B0F1A` | 页面最底层背景 |
| `--bg-surface` | `#111827` | 区块表面 |
| `--bg-card` | `#151C2C` | 卡片 |
| `--bg-elevated` | `#1B2437` | 弹层/抽屉/下拉 |
| `--primary` | `#22D3EE` | 主色（量子青）：主按钮/链接/选中态/图表主系列 |
| `--accent` | `#8B5CF6` | 强调紫：渐变点缀、AI 元素、数据高亮 |
| `--success/--warning/--danger/--info` | `#34D399 / #FBBF24 / #F87171 / #60A5FA` | 语义色 + 状态灯 |
| `--text-primary/--text-secondary/--text-muted` | `#E5E9F0 / #94A3B8 / #64748B` | 文字三级 |
| `--border` | `#1F2A3D`（强：`#263349`） | 分隔与描边 |
| `--radius-card/--radius-control` | `12px / 8px` | 圆角 |
| `--glow` | `0 0 0 1px rgba(34,211,238,.25), 0 8px 32px -8px rgba(34,211,238,.35)` | 主操作聚焦光晕 |
| 字体 | Inter / SF Pro + `JetBrains Mono`（数字、代码、tokens 值） | 等宽数字用于指标卡 |

**动效规范**（时长/缓动统一）：

| 动效 | 定义 | 使用处 |
|---|---|---|
| `fade-up` | `300ms cubic-bezier(.22,1,.36,1)`，opacity 0→1 + translateY 8px→0 | 页面区块入场、抽屉内容 |
| `count-up` | 数字 600ms ease-out 滚动 | 指标卡（请求/token/成本） |
| `pulse-dot` | 2s infinite 呼吸（scale 1→1.35, opacity 1→.4） | 渠道状态灯：在线=绿、拉黑=红闪烁（1s）、禁用=灰常亮、待配置=黄 |
| `typing-caret` | 光标 `800ms step-end` 闪烁 | Playground 流式输出末尾 |
| `skeleton-shimmer` | 1.2s linear 渐变扫过 | 表格/卡片加载骨架 |
| 交互过渡 | 悬停/聚焦 `150ms ease`；弹层 `200ms` 缩放+淡入 | 全站统一 |

**页面清单（9 页）与布局约定**：左侧固定 220px 暗色侧边栏（Logo「Zone LLM Gateway」+ 菜单 + 底部告警红点与退出），顶部 56px 工具条（面包屑 + 环境 pill「dev」+ 管理员头像）；内容区 `--bg-deep` 上铺卡片网格。`prototype/index.html` 为导航入口页（页面缩略卡跳转）。

### D7 · 测试映射与覆盖门槛（全量化测试）

| 层 | 范围 | 门槛 |
|---|---|---|
| 单元测试 | RouteSelector（优先级/权重/拉黑过滤/降级重试）、容灾错误分类表（§7.3 全部分支）、限流 Lua、配额 checkpoint 合并、AES-GCM、Key 生成/哈希、脱敏、cURL 生成 | core+common 行覆盖 ≥ 70%，全部分类分支覆盖 |
| 适配层测试 | 5 个 provider 的请求归一化与 SSE usage 解析（真实录制样本回放） | 每家至少 流式+非流式+异常 三用例 |
| 集成测试 | mock 渠道全链路：鉴权→限流→配额→容灾注入→落库→聚合；Redis 清空恢复；Playground 归属 | 每个规格 Scenario 至少 1 个集成用例或显式走查项 |
| 端到端 | 真实 zhipu（max_tokens=1 控成本）：流式/非流式/视觉抽查 + 接入代码片段实跑 | 通过率 100% |
| 压测 | k6：200 并发 SSE（mock），断连取消专项 | NFR-01/02 达标 |
| 前端验收 | 逐页浏览器截图与原型并排对照 + 控制台零报错 + 主题令牌抽查 | 9 页全部通过 |

### D8 · 凭据与安全基线沿用

完全沿用 docs/02 §8（Key SHA-256+salt、AES-256-GCM ENCRYPTED 模式、JWT、审计 AOP、CORS、脱敏）。补充决策：ENCRYPTED 模式本轮实现但**默认全部渠道走 ENV_REF**；AES 主密钥未配置时用代码内置 dev 派生值并 WARN 日志（总纲义务：若启用 `LLM_GW_MASTER_KEY` 槽位，先加根 `.env` 再回填第六节）。管理员初始账号 `admin / admin123`（bcrypt 入种子数据，dev 场景）。

## Risks / Trade-offs

- [上游 SSE 细节差异导致解析失败] → 透传与解析分离，解析失败仅退化为估算计量；录制样本回放测试兜底
- [断连后上游未取消白烧 token] → emitter 生命周期钩子 dispose + k6 断连专项用例验收
- [request_log 写入放大] → 有界队列微批 + 满载丢弃计数暴露到监控大盘
- [Redis 故障] → 限流/配额降级矩阵（usage-governance 规格）；checkpoint 兜底
- [antd5 暗色主题与原型偏差] → darkAlgorithm + token 全量映射 D6 令牌；截图对照验收拦截
- [Playground 与真实流量混淆] → 独立"Playground"虚拟应用归属，统计/日志可过滤
- [并发 SSE 压测不达标] → 虚拟线程已开启；k6 先行验证，瓶颈点（JSON 解析、日志微批）可配降级

## Migration Plan

绿地无迁移。交付顺序：① 建库建表 + 种子 → ② 后端（common→dao→upstream→core→proxy/admin→bootstrap）→ ③ prototype/ → ④ web/ → ⑤ 测试收口。回滚 = 停进程 + `DROP DATABASE zone_llm_gateway`（开发期数据，无生产依赖）。

## Open Questions

无阻塞项。唯一待办在交付时执行：总纲第五节 #34 备注、第十节变更记录回填；如启用 ENCRYPTED 凭据或自定义 JWT 密钥，先补根 `.env` 槽位并回填第六节。
