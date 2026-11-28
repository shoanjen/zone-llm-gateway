# Proposal · refactor-ddd-boot-alignment

## Why

zone-boot-template 已定稿为工作区后端标准骨架（DDD 六模块分层 + zone-middleware-suite 二方包 + ArchUnit 守护，见其 `docs/接入手册.md`），而 zone-llm-gateway 后端是该规范定稿前搭的旧结构：7 个模块按技术职能切分（common/dao/upstream/core/admin/proxy/bootstrap），分层边界无守护，且自有一套与二方包重复的基础设施轮子（`Result`/`ErrorCode`/`GatewayException`/异常 advice/TraceIds）。功能已全量交付且测试全绿（92 单测 + 7 集成 + e2e），是结构迁移的安全窗口；后续所有行为变更都应在标准骨架上做，越晚迁移失配成本越高。

## What Changes

- **模块重组（server 7 → 6 模块 DDD）**：`gateway-{common,dao,upstream,core,admin,proxy,bootstrap}` → `zone-llm-gateway-{common,domain,infrastructure,service,web,bootstrap}`，依赖方向 `web → service → domain ← infrastructure`，bootstrap 为唯一装配根并显式聚合 infrastructure；数据面管线（auth/ratelimit/quota/route/failover/meter…）按领域模型 / 领域服务 / 仓储接口 / 网关防腐接口归位。
- **zone-middleware-suite 二方包接入**：`suite`（`<type>pom</type>`）落 bootstrap，`database`/`http` 落 infrastructure，`log`（ZoneLog 门面）落 service/web（service 显式声明 spring-tx）；开启 web 两开关（全局异常处理 + Trace Filter），退役自有 `Result`/`GatewayException`/管理面 advice/`TraceIds` 轮子。
- **管理面契约切换** **BREAKING**：`/api/admin/**` 统一返回体切 `ZoneResult`（外壳 success/code/message/data 与现状同形），错误码从字符串码（`unauthorized`/`conflict`…）切 BIZ/SYS 码体系（校验异常 BIZ-4001、未授权 BIZ-4002、自定义业务码落 BIZ-7xxx 段并登记映射）；`/v1/**` 数据面 OpenAI 兼容协议、SSE 流式透传、错误格式**完全不变**，数据面自有异常处理器保留且优先级高于二方包 advice。
- **出站 HTTP 分治**：数据面 LLM 上游 SSE 流式保留 WebClient(reactor-netty)（ZoneHttpTemplate 不支持流式，总纲 IO 模型硬约束）；非流式出站（渠道健康探测等）迁 ZoneHttpTemplate 防腐实现。
- **ArchUnit 守护**：`DddLayerRulesTest` 六条规则随 bootstrap 落地（包名适配为 `com.zone.llmgateway`），违规即 `mvn test` 红。
- **前端适配（web/src/api）**：`client.ts` 的 `code === 'unauthorized'` 切 BIZ-4002，错误文案对齐；返回体外壳同形，页面组件零改动。
- **Flyway 启用**：`baseline-on-migrate` 纳管存量表（当前 13 张 `gw_*` DO，含 route-app-binding / add-provider-management 交付新增），存量脚本迁入 `classpath:db/migration`，后续表变更走版本脚本。
- **Knife4j 接入**：管理面 `/doc.html`（dev 开启、prod 禁用）。
- **配置骨架**：单 `application.yml` → `application-{dev,test,prod}.yml` 三环境（连接信息收敛 bootstrap，prod 走 `DB_*`/`REDIS_*` 环境变量）。
- **测试基线保持**：92 单测 + 7 集成 + e2e 七步全量迁移并保持绿；压测基线（8,880 流零丢帧）复测。

### 不变项（硬约束）

- 端口 8215（数据面与管理面同端口路径隔离）、MySQL `zone_llm_gateway`、Redis db4 + `lg:` 前缀、前端 5209 均不变；不新增中间件/容器/监听端口。
- fastjson2（禁 jackson）、Java 21 + Boot 3.5.x、MVC + SseEmitter + WebClient、虚拟线程开启——全部保持。
- LLM 凭据仍只读工作区根 `.env`（ENV_REF 引用），不新增密钥。

### 时序前置（用户已确认）

本变更实施前必须先清完在途变更：① apply `key-owner-identity`；② 归档 `build-llm-gateway`、`add-provider-management`、`add-route-name`。否则本变更的文件移动会使在途 tasks 路径失配。

## Capabilities

### New Capabilities

- `admin-api-contract`: 管理面 `/api/admin/**` 对外契约——统一返回体 ZoneResult 形状、错误码体系（BIZ/SYS 段与自定义段登记）、校验异常码、未授权语义、`Zone-Trace-Id` 头透传/回写、Knife4j 文档（dev）。数据面 `/v1/**` 契约不在本能力（由 build-llm-gateway 既有行为承载，本次不变）。

### Modified Capabilities

（无——`route-app-binding` 与 `key-owner-identity` 的规格措辞均为错误类别语义（如「route_not_found 类错误」「冲突错误」），不锚定具体码值，本次码值切换不影响其断言。）

## Impact

- **代码**：`server/` 全部 7 模块重组迁移（94 个主源文件 + 31 个测试文件的路径/包名/分层归属调整）；`web/src/api/client.ts` 小改；`scripts/sql-migrations` → `server/zone-llm-gateway-bootstrap/src/main/resources/db/migration`。
- **依赖**：新增 zone-middleware-suite（type=pom）+ database/http/log、knife4j（springdoc）、flyway-core、（test profile 可选 h2）；退役自有 Result/ErrorCode/GatewayException/TraceIds。
- **API 契约**：管理面错误码值 BREAKING 切换（外壳同形，前端仅需错误码判断与文案适配）；数据面 `/v1/**` 零变化。
- **数据库**：Flyway 接管 schema 演进（存量 13 张 gw_* 表 baseline）；库名/表结构不变。
- **文档**：AGENTS.md 存根速览、总纲第五节/第十节按需回填（无端口变更，仅备注结构）；zone-boot-template 手册无需变更。
