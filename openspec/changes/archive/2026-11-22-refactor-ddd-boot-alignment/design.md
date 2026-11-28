# Design · refactor-ddd-boot-alignment

## Context

现状勘察（2026-11-22）：

- server 为 7 模块按技术职能切分，包前缀 `com.zone.llmgateway`，主类 `GatewayApplication`（gateway-bootstrap），单 `application.yml`，无 ArchUnit。
- `GatewayPipeline` 是数据面与 Playground 共用唯一调用入口：`RateLimiter → ConcurrencyLimiter → QuotaService → FailoverEngine → 计量(异步事件) → 配额累加`，上游经 `OpenAiCompatUpstream`（WebClient SSE，返回 `Flux<UpstreamFrame>`），Controller 用 SseEmitter 桥接。
- **真实分层违规**：admin Controller 直接注入 `GwAppMapper`/`GwApiKeyMapper` 做数据访问与 DTO 组装（如 RouteController）；core 直接依赖 `dao.entity.GwModel`；自有 `Result`/`ErrorCode`/`GatewayException`/`TraceIds`（ULID）与二方包能力重复。
- dao 已有 13 张 `gw_*` DO（含 route-app-binding 新增）；测试基线 92 单测 + 7 集成 + e2e；项目**非 git 仓库**。
- 二方包 zone-middleware-suite 全构件已装入本地仓库（`~/Softwares/maven_repo/com/zone/middleware/`）；`ZoneHttpTemplate` 无流式支持（已验证）。

约束来源：工作区根 AGENTS.md + 本项目 openspec/config.yaml context（fastjson2 禁 jackson、MVC + SseEmitter + WebClient、8215/zone_llm_gateway/Redis db4 `lg:` 前缀不变、凭据只读根 `.env`）。动机见 proposal.md。

## Goals / Non-Goals

**Goals:**

- 后端结构 1:1 对齐 zone-boot-template：六模块 DDD + 依赖倒置 + ArchUnit 六条守护（`mvn test` 强制）。
- zone-middleware-suite 按手册 §7 落位，退役自有重复轮子；管理面契约切 ZoneResult 体系。
- 行为零回归：数据面协议/流式/压测基线、92+7+e2e 测试全绿。

**Non-Goals:**

- 不改前端页面结构/原型还原成果（仅 client.ts 错误码单点 + 文案）。
- 不改数据面协议行为、不拆管理面端口、不引 WebFlux/Spring AI、不动表结构与库名。
- 不在本变更内实现 key-owner-identity 等在途行为变更（时序前置见 proposal）。

## Decisions

### D1 六模块映射表（搬迁即修复 ArchUnit 违规）

| 现状 | 目标模块.包 | 说明 |
|---|---|---|
| gateway-common `util` | `common.util` | 纯工具（SensitiveMasker 等）；fastjson2 基础 starter 也声明在 common（模板惯例） |
| gateway-common `api.Result/ErrorCode/GatewayException` | **退役** | 管理面切 `ZoneResult`/`ZoneBusinessException`（D5）；数据面错误体 DTO 迁 `web`（OpenAI 格式，D4） |
| gateway-common `trace.TraceIds` | **退役** | traceId 生成/透传/回写交 zone-middleware-web Trace Filter（管理面 + 数据面统一 `Zone-Trace-Id` 头）；数据面错误体取 traceId 走 Trace Filter 上下文，若二方包未暴露读取 API 则保留 TraceIds 于 `common.util` 作兜底（实施时按二方包 API 定） |
| gateway-dao `entity` | `infrastructure.persistence.dataobject`（DO，MP 注解唯一落点） | 13 张 `gw_*` DO + `persistence.converter` DO↔实体转换器 |
| gateway-dao `mapper` | `infrastructure.persistence.mapper` + XML | `@MapperScan` 指 `com.zone.llmgateway.infrastructure.persistence.mapper` |
| 新增 | `domain.entity/valueobject/service/event/repository/gateway` | 领域实体充血化：签发/禁用/轮换/三层路由解析/配额判定等规则入实体方法与领域服务；仓储接口（配置/密钥/应用/路由/配额/用量读取）与上游防腐接口 `LlmUpstreamGateway` 定义在 domain，实现在 infrastructure |
| gateway-core `route/auth/ratelimit/quota/failover/meter` 纯规则部分 | `domain`（领域服务 + 值对象） | RouteBindingResolver 三层优先级、AccessChain 判定、FailoverEngine 选择规则、UsageEvent/MeterWindow 等；Redis/DB 触达部分以仓储接口抽象 |
| gateway-core Redis/DB 触达实现 | `infrastructure`（仓储实现 + `gateway`） | 限流计数/并发/配额扣减/黑名单（Redis）、ConfigCache（DB+Redis）、AggregationService 定时聚合落库、AlertEvaluator/NotificationService 外发 |
| gateway-core `pipeline.GatewayPipeline` | `service`（应用服务） | 用例编排 + 事务边界；`@Transactional` 落此处；依赖只允许 domain 接口 |
| gateway-admin `controller/*` 12 个 | `web.controller` | **只注入应用服务**：现直接注入 Mapper 的部分（RouteController 等）抽应用服务落 `service`，Controller 三件事 |
| gateway-admin `security`（JWT） | `web.interceptor` + `service` 认证应用服务 | 登录/签发 JWT 在 service，校验拦截在 web Interceptor |
| gateway-admin `advice` | **退役** | 由 zone-middleware-web 全局异常处理接管（D5） |
| gateway-admin `audit`（Audited/AuditService） | 注解+切面落 `web`，落库走 `service` → 仓储 | AOP 依赖 starter-web/aop 已在 common 声明 |
| gateway-admin `env` | `infrastructure.gateway` 实现 | 环境变量/凭据 ENV_REF 解析为防腐接口 |
| gateway-upstream `OpenAiCompatUpstream` | `infrastructure.gateway`（实现 `LlmUpstreamGateway`） | WebClient SSE 实现唯一落点（D4） |
| gateway-proxy `controller`（ChatCompletion/Models） | `web.controller` | SseEmitter 桥接，只调应用服务 |
| gateway-proxy `advice.DataPlaneExceptionHandler` | `web.advice` | 保留且优先级高于二方包全局 advice（D5） |
| gateway-bootstrap `GatewayApplication`/config | `bootstrap` | 主类名保留；新增 ArchUnit `DddLayerRulesTest`（六条规则包名适配 `com.zone.llmgateway`） |

模块/坐标命名：`zone-llm-gateway-{common,domain,infrastructure,service,web,bootstrap}`（保留「前缀-分层」，手册 Step 3），根坐标 `com.zone.llmgateway:zone-llm-gateway-server` 不变，包前缀 `com.zone.llmgateway` 不变。

### D2 二方包坐标落点与配置（手册 §7 逐条对齐）

- `zone-middleware-suite`（**`<type>pom</type>`**，阻断级坑）→ bootstrap；`zone-middleware-database` + `zone-middleware-http` → infrastructure；`zone-middleware-log` → service、web；service 显式声明 `org.springframework:spring-tx`。
- web 两开关 `exception-advice-enabled: true` + `trace-filter-enabled: true`；security `sign.enabled: false`（无签名场景）。
- 连接/池全部 Spring 官方键（`spring.datasource.*`、`spring.data.redis.*`、`spring.flyway.*`）；zone 键只留行为项。
- 已知共存点：suite 引入后 `BusinessError.DATA_NOT_FOUND=BIZ-4004` 等内置枚举直接复用；MyBatis-Plus 版本由 zone-middleware-database 钉版，根 POM 自带 3.5.12 版本管理与之冲突时以二方包为准（实施时核对 `mvn dependency:tree`，MyBatis-Plus 3.5.12 null-patch 坑见 memory，升级需回归分页/空更新用例）。

### D3 数据面 SSE 分治（防腐接口签名带 Flux）

- domain 定义 `LlmUpstreamGateway`，签名 `Flux<UpstreamFrame>`：reactor-core 不在 ArchUnit 规则 1 禁用列表（org.springframework/com.baomidou/jakarta.servlet/com.zone.middleware），domain 保持 Spring/MP/Servlet 零依赖的同时避免自造回调式流抽象。备选「domain 定义回调接口 + infrastructure 转 Flux」被否：双倍适配层复杂度，无可观察收益。
- `OpenAiCompatUpstream`（WebClient reactor-netty）落 infrastructure 实现；ZoneHttpTemplate 用于**非流式**出站（渠道健康探测、供应商模型列表拉取等），同为防腐接口实现。
- SseEmitter 桥接、心跳、结束语义全部留在 `web.controller` + service 应用服务；**WebClient/SseEmitter 用法一行不改**（压测基线风险隔离）。

### D4 管理面契约切换（对应 spec admin-api-contract）

- Controller 返回 `ZoneResult.ok(res)`；业务错误抛 `ZoneBusinessException(BusinessError, "补充消息")`；校验注解在 Req（继承二方包 `BaseRequest`），由二方包全局 advice 转 BIZ-4001。
- 错误码映射：`unauthorized→BIZ-4002`、`forbidden→BIZ-4003`、`not_found→BIZ-4004`（内置枚举优先复用）；网关特有类别（route_not_found、app_disabled、invalid_api_key、conflict 等）落 `BIZ-7xxx` 段，实施时建 `docs/错误码登记.md`（码值→类别→语义→旧码），与 spec「类别一一对应、不合并」要求闭环。
- 管理面自有 `GlobalExceptionHandler`-类 advice 退役（模板同款动作，手册 §7.3）；`DataPlaneExceptionHandler` 保留并声明更高优先级（二方包 advice `@Order` 最低、可被覆盖，手册明示此扩展点），保证数据面 OpenAI 错误格式不被 ZoneResult 包装。
- 登录限流/锁定、JWT 签发逻辑随认证应用服务迁移，行为不变（401 语义切 BIZ-4002 码值）。

### D5 Flyway 纳管（用户已确认启用）

- `V1__init_schema.sql`（现有 `scripts/sql-migrations` 汇总为单基线脚本，幂等建表）+ `baseline-on-migrate=true`、`baselineVersion=1`：存量 dev 库首次启动仅标记基线不执行 DDL；全新库（test H2 或重建）跑 V1 建全量 schema。后续变更走 `V2__xxx.sql` 递增。
- 存量目录 `scripts/sql-migrations` 保留为历史归档（只读），以 Flyway 脚本为唯一演进入口。

### D6 Knife4j 与配置三环境

- knife4j（openapi3-jakarta）+ springdoc starter 声明在 common（模板惯例）；dev 开 `/doc.html`（basic admin/123456，实施时改默认口令）、prod `springdoc.api-docs.enabled=false` 禁用；仅管理面 `/api/admin/**` 分组，数据面不进文档。
- 配置收敛 bootstrap：`application.yml`（默认激活 dev）+ `application-{dev,test,prod}.yml`；prod 连接走 `DB_*`/`REDIS_*` 环境变量；`spring.application.name=zone-llm-gateway`、`logging.file.name=logs/zone-llm-gateway.log`；`mybatis-plus.type-aliases-package` 指向新 DO 包。

### D7 Redis 接入姿势

- 连接仍走官方键 `spring.data.redis.database=4`（共享实例无密码）；现有热路径 `StringRedisTemplate` 用法（RateLimiter/QuotaService/BlacklistService 的 Lua 与计数）**包路径迁移、逻辑零改动**，避免热路径行为漂移；suite 附带的 `ZoneRedisTemplate` 仅供新增非热路径代码选用，不强制迁移存量。

### D8 迁移方式（项目非 git 仓库）

- 开始前对 `server/` 全量快照备份至工作区外临时目录（tar 包，记录日期）。
- 单分支内一次性重组、小步提交语义（每完成一个模块搬迁即 `mvn clean test` 全绿再进行下一块）；顺序：六模块空壳 + ArchUnit 先立 → common/domain → infrastructure → service → web → bootstrap 收敛 → 退役旧模块目录 → 契约切换（后端码 + 前端）→ Flyway/Knife4j → 回归。
- 每步残留自查：`grep -rn "gateway-common\|gateway-dao\|gateway-core\|gateway-admin\|gateway-proxy\|gateway-upstream"` 在新结构中应零命中（bootstrap 模块名除外）。

## Risks / Trade-offs

- [数据面热路径回归（限流/配额/黑名单/流式）] → 三道防线：Redis key 与算法零改动只迁包路径；7 例集成 + DataPlaneIntegrationTest 逐场景断言；压测复测 8,880 流零丢帧基线后才算完成。
- [二方包全局 advice 吞掉数据面异常（错误格式被 ZoneResult 化）] → DataPlaneExceptionHandler 显式更高优先级 + 集成测试断言 OpenAI 错误体形状（spec 契约面隔离场景）。
- [ArchUnit 迁移期大面积红（admin 直注 Mapper 等既有违规集中暴露）] → D1 映射表先行；ArchUnit 在骨架期即落地，每步搬迁保持全绿，禁止「最后统一修红」。
- [MyBatis-Plus 版本被二方包钉版拖动] → 实施首日 `mvn dependency:tree` 核对；若被动升级 3.5.12→x，回归 null-patch/分页已知坑用例（见 memory）后再继续。
- [ZoneResult 码切换遗漏前端展示] → client.ts 单点改动 + 登录页/工作台/弹窗错误文案全量冒烟截图对照 prototype。
- [Flyway baseline 误伤存量 dev 库] → 先在废弃 schema 名上演练 dry-run；`baseline-on-migrate` 只标记不执行 DDL 的行为用日志验证。
- [TraceIds 退役后数据面错误体 traceId 来源缺失] → 实施首日验证二方包 Trace 上下文读取 API；不满足则 TraceIds 留 common 兜底（已在 D1 写明退路，不阻塞）。
- [时序前置未完成即开工] → tasks 第一项为硬闸门：key-owner-identity 未 apply、三个已交付变更未归档时，后续任务一律不启动。

## Migration Plan

1. **前置闸门**：apply key-owner-identity → 归档 build-llm-gateway / add-provider-management / add-route-name（specs 基线干净）。
2. **备份**：`server/` 快照 tar。
3. **骨架**：六模块空壳 + 根 POM 改造 + ArchUnit 六条绿。
4. **搬迁**：按 D8 顺序逐模块迁移，每步全绿；退役旧模块与自有轮子。
5. **契约切换**：ZoneResult/BIZ 码 + 错误码登记文档 + client.ts/文案适配。
6. **运维增强**：Flyway 基线（D5）→ Knife4j（D6）→ 三环境配置收敛。
7. **回归验收**：`mvn clean package` 六模块绿 → 92 单测/7 集成/e2e 七步 → 压测复测 → 浏览器逐页截图对照 prototype → AGENTS.md 存根与总纲备注回填。
8. **回滚策略**：任一步不可恢复性失败 → 用快照还原 `server/`，按 tasks 已完成清单定位回滚点（无外部副作用：未动表结构/端口/凭据，回滚零成本）。

## Open Questions

（无——BIZ-7xxx 具体码值分配、TraceIds 去留两项均已给出实施期决策路径，不影响方案与任务拆分。）
