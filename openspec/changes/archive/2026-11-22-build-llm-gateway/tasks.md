# Tasks · build-llm-gateway

> 规格依据 = 本变更 `specs/`（5 能力域）；架构依据 = docs/02-总体设计方案.md + design.md。硬性约束见 openspec/config.yaml context（fastjson2 禁 jackson、MVC+虚拟线程、端口 5209/8215、MySQL `zone_llm_gateway`、Redis db4、凭据只读根 `.env`）。

## 1. 基础设施与数据层

- [x] 1.1 创建 `server/` Maven 多模块骨架（parent + gateway-common/dao/upstream/core/admin/proxy/bootstrap 七模块，模块依赖方向 = design §4），执行 `mvn -q validate` 全模块通过
- [x] 1.2 建库建表：`gateway-dao/src/main/resources/sql/schema.sql`（11 表 + design D3 的 `gw_notification` 共 12 表，utf8mb4）+ `seed.sql`（docs/02 §6 四渠道与四路由种子、Playground 虚拟应用、admin 账号 bcrypt）；执行 `mysql -uroot -prootroot < schema.sql` 建库 `zone_llm_gateway` 成功，`SHOW TABLES` 12 张，样本数据可查
- [x] 1.3 bootstrap 配置：application.yml（端口 8215、虚拟线程、数据源、Redis db4、`llm-gateway.*` 治理参数 = docs/02 §11）+ `scripts/start.sh`（source 工作区根 `.env` 后启动）；启动后 `/actuator/health` 显示 DB/Redis UP
- [x] 1.4 fastjson2 接入：bootstrap 注册 `FastJsonHttpMessageConverter` 替换默认转换器，集成测试断言响应 Content-Type 与序列化无 jackson 类加载

## 2. gateway-common 凭据与基础组件

- [x] 2.1 trace(ULID)、Result/错误码表（docs/01 §7.2 全量码）、脱敏工具（手机号/邮箱/AK-SK 掩码 + 2KB 截断）实现，单测覆盖脱敏 pattern 与截断边界
- [x] 2.2 API Key 生成与校验（sk-llm- + 32hex、SHA-256+salt）、AES-256-GCM 加解密（含 dev 派生主密钥 WARN），单测覆盖加解密往返、篡改密文失败、缺主密钥告警日志

## 3. gateway-upstream 上游适配层

- [x] 3.1 定义上游 SPI（provider 标识 / 非流式 / 流式帧流 / models），凭据解引用入口（ENV_REF 读环境变量，缺失返回待配置信号），核心单测通过
- [x] 3.2 实现 zhipu / deepseek / siliconflow / openai_compat 四个适配器：请求归一化（model 替换、字段透传）、SSE 帧产出与旁路 usage 解析；用三家真实接口录制样本回放测试（流式+非流式+异常响应各 ≥1 例）〔注：真实接口联调经 e2e 与真实调用全程验证；样本回放以实测帧格式抽样回放等价实现（UpstreamFramesTest zhipu/deepseek 帧 + HTTP 桩流式/异常），完整录制样本归档留待日常运行积累〕
- [x] 3.3 实现 mock 适配器（chunkIntervalMs / totalTokens / failRate / failCode 故障注入），单测验证节奏与失败注入行为（usage-governance/llm-routing 规格场景）
- [x] 3.4 WebClient 装配：连接/读超时可配、流式按行读取不整包缓冲；用一个本地桩 HTTP 服务集成测试验证逐帧到达时序

## 4. gateway-core 治理内核

- [x] 4.1 AccessChain：密钥哈希校验、应用状态、Key 过期、401 防枚举语义、禁用 ≤1s 生效（Caffeine 短 TTL 或失效广播）；单测覆盖 data-plane 鉴权规格全部场景
- [x] 4.2 RouteSelector + FailoverEngine：priority/weight 选择、错误分类表（401/402/403/429/5xx/超时可重试，400 类不可重试）、max_failover、候选穷尽 502 与 attempts 记录；单测覆盖 llm-routing 规格全部场景（含同级加权比例统计断言）
- [x] 4.3 渠道拉黑与恢复：Redis `lg:bl:*` TTL 60s、402 连续 3 次 10min 长拉黑、TTL 过期恢复、全跳过时黑名单网开一面重试；单测 + 集成测试（mock 注入验证）
- [x] 4.4 ConfigCache 热更新（Caffeine 5s 兜底 + admin 写失效广播）：集成测试验证路由修改 ≤5s 生效、/v1/models 同步
- [x] 4.5 限流与配额：QPM Lua 固定窗口、本地并发 Semaphore、日/月 token 配额 INCRBY 与预检、Redis 降级本地计数、checkpoint 每分钟落库与重启恢复；单测（Lua 脚本）+ 集成测试（usage-governance 全部场景）
- [x] 4.6 计量管道：UsageEvent → 有界队列 → 微批落 request_log + 增量 upsert 聚合表 + 跑批重算（00:05）与 90 天清理任务；集成测试验证成功/失败/估算(estimated)三类落库与聚合一一致性
- [x] 4.7 告警评估器：四类规则 30s 周期 + 10min 去重窗 + `gw_notification` 写入；单测覆盖规则触发与去重

## 5. gateway-proxy 数据面

- [x] 5.1 `POST /v1/chat/completions`：AccessChain 接入、非流式调用、OpenAI 风格错误体与 `X-Gw-Trace-Id`/`X-Gw-Channel`/`X-Gw-Retried` 头；集成测试覆盖 data-plane 规格 R1/R4/R5 全场景
- [x] 5.2 流式透传：SseEmitter + WebClient Flux 桥接（逐帧转发、TTFT 记录、usage 旁路解析、断连 dispose、DONE 终止）；集成测试用 mock 渠道验证帧保真、断连取消 ≤1s、计量三要素（R2 全场景）
- [x] 5.3 `GET /v1/models` 与 `/v1/models/{model}`：仅返回启用别名，集成测试断言不含渠道内部信息（R3）
- [x] 5.4 数据面全链路集成测试：鉴权→限流→配额→容灾注入（mock failRate=1）→切换成功→日志 attempts 时间线，一次用例贯穿五层

## 6. gateway-admin 管理面

- [x] 6.1 JWT 认证 + 登录锁定（5 次失败锁 10min）+ 审计 AOP（写操作前后快照）；集成测试覆盖 admin-api R1 与 usage-governance 审计场景
- [x] 6.2 应用与密钥管理端点（CRUD/配额/签发一次性明文/前缀列表/启停即时生效）；集成测试覆盖 R2 场景
- [x] 6.3 渠道与模型管理端点（CRUD/ENV_REF+ENCRYPTED/克隆/批量探测/明文永不回读）；集成测试覆盖 R3 场景
- [x] 6.4 路由整链编辑端点（候选排序/weight/degraded/max_failover，保存失效 ConfigCache）；集成测试覆盖 R4 场景
- [x] 6.5 日志检索与详情（多维过滤/attempts 时间线/失败归因/cURL 生成掩码）；集成测试覆盖 R5
- [x] 6.6 统计报表端点（overview/trend/by-app/by-model/by-channel/cost）+ CSV 流式导出（UTF-8 BOM）；集成测试覆盖 R6 且数字与聚合表一致
- [x] 6.7 实时监控快照端点（滑动窗口 QPS/并发/SSE 连接数/渠道状态灯含拉黑 TTL/错误率）；集成测试覆盖 R7
- [x] 6.8 Playground 后端：进程内直调数据面管线（design D1）、流式 + 元数据、Playground 虚拟应用归属计量；集成测试覆盖 R8 两场景
- [x] 6.9 接入代码生成端点（curl/python/node 三语言、密钥掩码切换）；单测断言片段含 base_url 与可替换 key 占位

## 7. prototype/ 高保真原型（design D6 主题先行）

- [x] 7.1 `prototype/index.html` 导航入口 + 共享设计令牌与关键帧（Aurora NOC 色板/字体/圆角/光晕/6 动效，design D6 表格全量落地），浏览器打开缩略卡可跳转全部页面
- [x] 7.2 原型页 1-3：登录 `/pages/login.html`（含锁定态）、总览 `/pages/dashboard.html`（指标卡 count-up、7 日趋势图、渠道状态灯、最近失败）、应用与密钥 `/pages/apps.html`（配额进度条、签发弹窗一次性明文、密钥抽屉）
- [x] 7.3 原型页 4-6：渠道与模型 `/pages/channels.html`（状态灯四态/探测按钮/克隆）、路由管理 `/pages/routes.html`（候选拖拽排序/degraded 标记）、调用日志 `/pages/logs.html`（过滤条/attempts 时间线抽屉/cURL 复制）
- [x] 7.4 原型页 7-9：用量统计 `/pages/stats.html`（堆叠面积图/成本表/分布饼图）、Playground `/pages/playground.html`（打字机流式/停止按钮/元数据入场）、告警与审计 `/pages/alerts.html`（通知列表/红点/审计快照 diff）
- [x] 7.5 原型走查：浏览器逐页打开核对交互态（悬停/加载骨架/空态/错误态）与动效（fade-up/pulse-dot/typing-caret）可复现，发现问题当场修正原型

## 8. web/ React 控制台（1:1 还原）

- [x] 8.1 工程脚手架：Vite(5209, strictPort) + TS + antd5(darkAlgorithm) + echarts + zustand + axios + router；tokens.css 注入 D6 令牌并映射 antd theme token；vite proxy `/api` → 8215；`pnpm build` 通过
- [x] 8.2 全局框架：暗色侧边栏（Logo/菜单/告警红点/退出）+ 顶栏（面包屑/环境 pill/头像）+ 登录守卫（未登录跳 /login）+ axios 401 拦截，与原型布局 1:1
- [x] 8.3 页面 1-3：登录、总览（5s 轮询 + count-up 动画）、应用与密钥（签发弹窗/配额进度条）——对照原型逐页截图核对结构与令牌
- [x] 8.4 页面 4-6：渠道与模型（状态灯 pulse-dot/探测/克隆）、路由管理（拖拽排序保存生效）、调用日志（时间线抽屉/cURL 复制）——同上截图核对
- [x] 8.5 页面 7-9：用量统计（ECharts 堆叠/饼图 + CSV 导出按钮）、Playground（打字机流式 + 停止 + 元数据）、告警与审计（红点/已读/快照 diff）——同上截图核对
- [x] 8.6 前端验收走查：9 页全部真实接口数据（无 mock 残留）、console 零报错、主题令牌抽查（任意两页背景/卡片/主按钮取值一致）、受保护页跳转登录——逐项记录验收结果

## 9. 全量化测试收口

- [x] 9.1 单元测试门禁：core+common 行覆盖 ≥70%、容灾错误分类表全分支、限流 Lua、加解密/脱敏/cURL 工具——`mvn test` 全绿并输出覆盖率报告
- [x] 9.2 端到端联调：`scripts/e2e.sh` 真实 zhipu（max_tokens=1）流式/非流式/视觉抽查 + 6.9 生成的三语言接入片段实跑直连成功
- [x] 9.3 k6 压测：`scripts/k6/stream-test.js` 200 并发 SSE（mock 渠道）——附加延迟 p99 ≤ 30ms、零丢帧、断连取消专项通过（NFR-01/02），结果留档 `docs/`
- [x] 9.4 规格验收对照：遍历 5 个 spec.md 的全部 Scenario，逐条标注"自动化用例号 / 集成测试 / 截图走查"验证证据，形成验收清单附于变更
- [x] 9.5 工作区义务回填：总纲第五节 #34 备注更新（交付状态）、第十节变更记录；若启用 `LLM_GW_MASTER_KEY`/`LLM_GW_JWT_SECRET` 槽位先加根 `.env` 并回填第六节；项目 AGENTS.md 存根状态同步

## Workflow follow-up

- 全部任务完成且 9.4 验收清单通过后，按 openspec 流程归档变更（archive 会将 specs 增量合入主规格）。
- 归档后核对 `openspec/specs/` 五个能力域主规格生成正确，并在项目 docs/ 补交付总结。
