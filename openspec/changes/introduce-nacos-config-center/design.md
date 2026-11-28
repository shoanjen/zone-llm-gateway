# Design

## Context

- CORS 白名单硬编码于 `WebConfig.addCorsMappings`（WebConfig.java:44），启动期被烘焙进 HandlerMapping——**运行期改 registry 无效**，因此「免重启生效」必须先换 CORS 机制再谈配置来源。
- 项目遵循 DDD 六模块（web→service→domain←infrastructure，ArchUnit 七条守护）；二方包 suite 消费版本 1.0.0-SNAPSHOT（不含 nacos 基线条目，且 suite 的 dependencyManagement 不随依赖传递——版本选择完全归本项目）。
- `openspec/config.yaml` context 含「不新增 Docker 容器/中间件」初始化快照约束，与本次引入冲突；按 proposal 约束修订项处理，随本变更落地修订该行。
- 配置键前缀约定 `llm-gateway.*`（`GatewayProperties` 位于 common）；密钥边界=根 `.env`（总纲第六节）；JSON 统一 fastjson2。

## Goals / Non-Goals

**Goals:**
- CORS 白名单（首个动态化配置项）免重启更新、值可追溯
- 配置中心不可用时的 fail-safe 启动与运行（本地兜底默认值、保持最近成功值）
- Nacos 依赖与凭据严格关在 infra / 根 `.env`，ArchUnit 与既有分层守护不受扰动

**Non-Goals:**
- 不做 workspace 级共享配置中心（单项目归属，owner 已裁决）；不做 namespace/环境矩阵规划
- 不做控制台 UI 化的白名单管理（Nacos 原生控制台够用）；管理面审计切面不覆盖 Nacos 侧变更（Nacos 自带历史）
- 不动态化其他配置键——QPM/渠道/路由/审计等已有 DB + 控制台方案
- 数据面 `/v1` 不开 CORS 的既有决策不变；不引入 Spring Cloud 全家桶 / bootstrap 机制

## Decisions

**D1 接入组件：`spring-alibaba-nacos-config` 2023.0.3.3（官方 Boot 3 独立组件）**
备选：裸 nacos-client 自建适配层（功能需自维护：初始拉取/failover/typed binding）；nacos-spring-boot-starter（Boot 2 血统，jakarta 不兼容，排除）；SCA 完整 starter（拖 spring-cloud context 机制，本项目无服务发现/注册需求）。POM 已核实该组件零 Spring Cloud 依赖、传递 nacos-client 2.4.2；走 `spring.config.import`（无 bootstrap）。nacos-client 不额外钉版（组件上游测试组合优先；suite 3.3.0 基线在 1.0.1-SNAPSHOT 且不传递，无冲突）。

**D2 CORS 机制换装：`CorsFilter`（FilterRegistrationBean 挂 `/api/*`）**
备选：`UrlBasedCorsConfigurationSource` 替换底层 map（依赖 AbstractHandlerMapping per-request 查询路径的内部时序，语义较隐晦）。Filter 仅注册到 `/api/*` URL pattern：`/v1` 根本不经过该 Filter，数据面无 CORS 由部署面天然满足（规格场景仍保留为回归守护）；Filter 内 per-request 读 domain 接口，原子替换白名单即热更。methods/headers/maxAge 维持既有值（GET/POST/PUT/DELETE/OPTIONS、*、3600）。

**D3 值通道：Holder 自管 ConfigService（裸 nacos-client API）→ 原子 holder**
【apply 期降级登记，D1 风险表退路 ladder 实际执行】原计划 `@NacosConfigListener(initNotify=true)`/NacosConfigManager 通道——spike 实证 GA `2023.0.3.3` 的属性组装**未把 `spring.nacos.config.username/password` 传进 nacos-client**（客户端零登录记录、服务端 User not found；该能力系 docs/next 文档线特性）。凭据缺口下无论注解是否可用，任何经组件 NacosConfigManager 的通道都会 401，故统一降级为：Holder 经 `NacosFactory.createConfigService(Properties)` 自管连接，凭据经 `PropertyKeyConst.USERNAME/PASSWORD` 确定性传入（读 `spring.nacos.config.*` 键），`getConfigAndSignListener` 一步完成「初始值 + 监听注册」（initNotify 语义等价）。`spring.config.import` 行随同移除（其独立客户端同样拿不到凭据，且值通道本就唯一归 Holder）。兜底语义不变：初值取本地兜底键 `llm-gateway.cors.allowed-origins`（GatewayProperties 扩展，默认 = 现硬编码 4 个 localhost origin），Listener 收到推送后 `AtomicReference` 整表替换；「初始本地默认 → 连接后覆盖 → 中断保持最近值」时序显式可控。JSON payload 用 fastjson2（JsonUtil 收口）解析。

**D4 防腐分层：domain 接口 `CorsPolicyProvider` + infra `NacosCorsPolicyHolder` + web `CorsFilter`**
与 `SessionTokenGateway` 先例同构：Nacos starter 依赖声明在 infra pom，web 仅依赖 domain 接口；ArchUnit 七条零改动。common 的 `GatewayProperties` 扩展 `cors.allowed-origins` 兜底键（infra 读 common 属允许方向）。

**D5 部署：Docker standalone + MySQL 存储（独立库 `nacos_config`），归属本项目**
备选：derby 内嵌（数据随容器销毁，不合 workspace MySQL 共享哲学）；集群模式（单机开发过重）。compose 落 `infra/nacos-compose.yaml`（先例：mistake-qdrant 的 qdrant-compose.yaml 归属模式）。镜像 `nacos/nacos-server` 3.x（拉取用 daocloud 加速前缀惯例）；容器名 `llmgw-nacos`。端口家族 8848（API）+ 9848/9849（gRPC，=8848+1000）预映射，**部署时按总纲 4.2 双重检查**（lsof + 第五节总表）后登记；Nacos 3.x 控制台若为独立端口（默认 8080）必须显式改非 8080（热门端口禁用）并一并登记。MySQL 存储配置键 3.x 可能有变（2.x 为 `spring.sql.init.platform=mysql`），部署时核实。

**D6 凭据：根 `.env` 新槽位 `NACOS_USERNAME` / `NACOS_PASSWORD`**
对齐 `ZONE_SIGN_SECRET` 下发模型：dev/test yml 显式回退值 + **prod 无回退**（缺失即连接失败 → 走 fail-safe 本地兜底，不阻塞启动）；Nacos 服务端开鉴权（3.x 默认开）；总纲第六节脱敏登记。

**D7 配置项约定：dataId `zone-llm-gateway.json`，group `ZONE_LLM_GATEWAY`，默认 namespace**
单项目归属下用 group 表达项目边界（控制台可读性优于 DEFAULT_GROUP）；payload 形如 `{"cors":{"allowedOrigins":[...]}}`；初始发布内容 = 现硬编码 4 个 origin（保证换装前后行为等价，回归可 diff）。

## Risks / Trade-offs

- [`@NacosConfigListener`/GA 版本注解可用性（docs/next 为预发布文档线）] → spike 第一步编译期验证；不可用则降级组件原生 ConfigService API 或退 D1 备选「裸客户端适配层」（备案 ladder）
- [client 2.4.2 ↔ Nacos Server 3.x 兼容性] → spike 连通性验证；退路：钉 client 3.3.0 → 再退 Server 2.5.x
- [Boot 3.5 上组件运行未官方声明（编译基线 3.2.9）] → spike 启动实证；ConfigData SPI 段稳定，预期低风险
- [3.x MySQL 存储配置键与 2.x 有变] → 部署时按官方文档核实，不在本设计预断
- [热更竞态] → `AtomicReference` 整表替换，无读改写交错；单测覆盖替换时序
- [端口/容器与总纲冲突] → 强制 4.2 双重检查流程；8848/9848/9849/控制台端口全部登记
- [浏览器持有 secret 的既有权衡不影响本变更] → Nacos 凭据仅在服务端 `.env`，前端零接触

## Migration Plan

1. 建库 `nacos_config`（root/rootroot 共享实例）→ 起容器（鉴权开）→ 根 `.env` 增槽位
2. 发布初始配置（D7 约定，内容=现硬编码白名单）
3. 应用改版上线（CorsFilter 换装 + starter 接入），启动三关键字验证（配置导入成功/initNotify 收到值/白名单生效）
4. **回滚**：应用 revert 回 addCorsMappings（外部契约不变，纯代码回退）；Nacos 容器可独立下线（fail-safe 兜底保证应用可用）；库与容器无数据迁移负担

## Open Questions

无遗留，spike 验证点全部落定（apply 实证）：
- 组件凭据缺口 → 已按 D1 退路降级为 Holder 自管 ConfigService（D3 降级登记），`spring.config.import` 移除
- client 2.4.2 ↔ Nacos Server 3.3.0 连通 ✓（登录 + 客户端鉴权全通，热更/兜底/回切真机实证）
- Boot 3.5.6 运行 ✓（启动 3.0s）
- MySQL 存储键 ✓：镜像模板以 `nacos.plugin.datasource.*` 为 3.3 规范键（`MYSQL_SERVICE_*` 环境变量经占位符直通）；`characterEncoding` 必须为 Java 编码名 `utf8`；schema 须手动导入镜像内 `mysql-schema.sql`；空库管理员经 `POST /nacos/v3/auth/user/admin` 初始化；v1 配置 API 已移除（走 `/nacos/v3/admin/cs/config`）——均登记总纲第三节 Nacos 行
- 控制台端口 = 容器内 8080 独立监听，宿主映射 8850（避热门端口 8080）
- 重连不重推初值（服务端仅推变更）→ Holder 增 10s 自愈重试环（订阅成功即停），4.4 实证停机→恢复自动回切
