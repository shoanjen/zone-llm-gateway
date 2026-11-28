# Tasks · refactor-ddd-boot-alignment

> 验证基线：每完成一个小节执行 `mvn clean test`（六模块全绿）再进入下一节；数据面相关小节额外跑 `DataPlaneIntegrationTest`。项目非 git 仓库，迁移全程依赖 2.1 的快照备份与逐步全绿。

## 1. 时序前置闸门（硬闸门，未完成不得开工）

- [x] 1.1 apply `key-owner-identity` 变更（走 /openspec-apply-change），确认 `mvn test` 全绿且签发表单/归属人功能可用
- [x] 1.2 归档 `build-llm-gateway`、`add-provider-management`、`add-route-name` 三个已交付变更（/openspec-bulk-archive-change），确认 `openspec list` 仅剩本变更、specs 基线含其行为规格
- [x] 1.3 `server/` 全量快照备份：`tar -czf` 至工作区外临时目录并记录文件路径与日期（项目非 git 仓库，回滚唯一依据）

## 2. 六模块骨架与 ArchUnit 先立

- [x] 2.1 根 POM 改造：`<modules>` 换为 `zone-llm-gateway-{common,domain,infrastructure,service,web,bootstrap}` 六模块；各模块 pom 建立（artifactId/parent/相互依赖坐标），bootstrap 聚合 infrastructure；验证 `mvn clean package` 空壳六模块绿
- [x] 2.2 二方包落位：bootstrap 声明 `zone-middleware-suite`（`<type>pom</type>`）、infrastructure 声明 `zone-middleware-database`+`zone-middleware-http`、service 声明 `zone-middleware-log`+显式 `spring-tx`、web 声明 `zone-middleware-log`；`mvn dependency:tree` 核对 MyBatis-Plus 钉版与 3.5.12 的差异并记录（命中 memory 已知坑需先定升级策略）
- [x] 2.3 ArchUnit `DddLayerRulesTest` 从模板复制并适配包名 `com.zone.llmgateway`（六条规则 + 规则 6 layeredArchitecture），在空壳上跑通全绿；类名/注释与 README 分层节一一对应
- [x] 2.4 配置三环境骨架：bootstrap `application.yml`（默认 dev）+ `application-{dev,test,prod}.yml`，web 两开关开、`sign.enabled: false`、`spring.data.redis.database=4`、`mybatis-plus.type-aliases-package` 指向新 DO 包、`spring.application.name=zone-llm-gateway`；验证 `mvn spring-boot:run` 启动日志命中 `zone-datasource/zone-redis/zone-log` 三关键字

## 3. common 与 domain 层搬迁

- [x] 3.1 common 搬迁：`util`（SensitiveMasker、fastjson2 工具）原样迁 `common.util`；knife4j/springdoc/fastjson2-extension-spring6 等基础 starter 声明收敛 common；删除 `api.Result/ErrorCode/GatewayException` 的管理面用途引用暂留编译通过的过渡 shim（本节结束时不删类，契约切换节删）；验证 common 模块单测绿
- [x] 3.2 领域模型提炼：13 张 `gw_*` 表对应领域实体充血化（签发/禁用/轮换规则、密钥-应用-路由关系、配额判定），值对象（模型名、渠道策略、用量窗口），DO 暂不迁移（domain 只建实体/值对象/接口）；每实体规则写实体方法并保留原单测断言语义，验证 domain 模块单测绿
- [x] 3.3 领域服务与接口：RouteBindingResolver 三层优先级解析、AccessChain 判定、FailoverEngine 选择规则迁 `domain.service`；定义仓储接口（配置/密钥/应用/路由/配额/用量/审计/通知读取）与防腐接口 `LlmUpstreamGateway`（签名 `Flux<UpstreamFrame>`）、健康探测接口；验证 `mvn test -pl zone-llm-gateway-domain` 绿且 ArchUnit 规则 1（domain 零框架依赖）绿

## 4. infrastructure 层搬迁

- [x] 4.1 DO/Mapper/Converter：`gateway-dao` 13 张 DO 迁 `infrastructure.persistence.dataobject`、Mapper+XML 迁 `persistence.mapper`、新增 DO↔实体 Converter（`persistence.converter`）；`@MapperScan` 指向新 mapper 包；验证 ArchUnit 规则 4 绿
- [x] 4.2 仓储实现：Redis 实现（限流计数/并发/配额扣减/黑名单，key 与 Lua 逻辑零改动）、DB 仓储实现（`persistence.repository`）、ConfigCache 实现迁 `infrastructure`；热路径 `StringRedisTemplate` 用法仅迁包路径；验证 RateLimiterTest/QuotaServiceTest/GovernanceServicesTest 原断言全绿
- [x] 4.3 外部网关实现：`OpenAiCompatUpstream`（WebClient SSE）迁 `infrastructure.gateway` 实现 `LlmUpstreamGateway`；健康探测/供应商模型列表用 ZoneHttpTemplate 实现防腐接口；env（ENV_REF 凭据解析）迁 `infrastructure.gateway`；验证上游 mock 单测绿
- [x] 4.4 定时与外发：AggregationService（聚合落库）、AlertEvaluator、NotificationService 迁 infrastructure；Flyway 启用：`V1__init_schema.sql`（存量建表汇总）+ `baseline-on-migrate=true`+`baselineVersion=1`，先在废弃 schema 名演练 dry-run 确认只标记不执行 DDL，再对 `zone_llm_gateway` 生效；验证启动无 Flyway 报错且 13 表齐全

## 5. service 层搬迁

- [x] 5.1 数据面应用服务：`GatewayPipeline` 迁 `service`（依赖只允许 domain 接口）；计量事件（UsageEvent/MeterWindow 发布/消费编排）随迁；验证 DataPlaneIntegrationTest 场景全绿
- [x] 5.2 管理面用例服务：为 12 个 Controller 的用例建应用服务（App/Key/Route/Channel/Provider/Stats/Log/Monitor/Notification/CodeGen/Playground/Auth），**消除 Controller 直注 Mapper**（RouteController 等的数据访问与组装下沉）；Req 继承 `BaseRequest`、校验注解入 Req、Res/Assembler 就位；验证各用例原单测迁移后全绿
- [x] 5.3 认证与审计：JWT 签发/登录限流逻辑入认证应用服务（行为不变，401 语义待契约节切 BIZ-4002）；审计 Audited 注解+切面落 web、AuditService 落库走仓储；验证登录/审计单测绿

## 6. web 层搬迁与契约切换

- [x] 6.1 控制器搬迁：ChatCompletion/Models（SseEmitter 桥接零改动）+ 12 个管理面 Controller 迁 `web.controller`，全部只注入应用服务、返回 `ZoneResult.ok(res)`；验证 ArchUnit 规则 2/3/6 全绿
- [x] 6.2 异常体系切换：退役管理面自有 advice 与 `Result/ErrorCode/GatewayException`；`DataPlaneExceptionHandler` 保留并声明高于二方包全局 advice 的优先级；集成测试断言：管理面错误体 `{success:false,code,message,data}`、数据面错误体 OpenAI 兼容格式（spec 契约面隔离两场景）
- [x] 6.3 错误码登记与切换：内置枚举复用（BIZ-4002/4003/4004）+ 网关类别落 BIZ-7xxx，建 `docs/错误码登记.md`（码值→类别→语义→旧码映射，覆盖 spec「类别语义保持」全部类别）；按登记表改抛 ZoneBusinessException；验证 route-app-binding/key-owner-identity 相关错误场景断言通过
- [x] 6.4 前端适配：`web/src/api/client.ts` 的 `code === 'unauthorized'` 改 `BIZ-4002` 判断；全站错误文案对齐新 message；验证登录态过期跳转、弹窗错误提示、工作台报错展示与 prototype 冒烟截图一致
- [x] 6.5 Knife4j：dev 开 `/doc.html`（basic 认证，改默认口令）仅管理面分组，prod 禁用；验证 dev 可访问文档页、prod 404
- [x] 6.6 退役清理：删除 `gateway-{common,dao,upstream,core,admin,proxy}` 旧模块目录与过渡 shim；残留自查 grep（design D8 命令）零命中；验证 `mvn clean package` 六模块绿、无旧坐标引用

## 7. 全量回归验收（集成验证）

> **7.1 迁移完成（累计 169 测试全绿：common 19 + domain 36 + infra 56 + service 40 + web 3 + ArchUnit 6 + 集成 9）。集成测试根因修复：测试属性禁用虚拟线程（surefire 环境下 Hikari 惰性建连挂起；生产 dev 行为不变）。ProviderResolverTest 语义并入 FailoverEngineTest；ListPaginationTest wrapper 语义由 impl 直测覆盖。
> **7.2 完成**：真机全链路（签发→models→chat zhipu→计量落库 route_source=APP→审计）+ 集成 9 场景（容灾/401 防枚举/SSE/配额恢复/QPM/绑定三层解析）。
> **7.1 进行中（2026-11-22 会话状态·二）**：六模块迁移完成；测试累计 106 绿（common 19 + domain 36 + infra 48 + service 3 + ArchUnit 6）+ ArchUnit 守护；旧模块已删除、start.sh 已更新、全链路真机验证通过（签发→/v1/models→chat 补全 zhipu 真实上游→计量落库 route_source=APP→审计切面 delete_key）、双平面契约冒烟全过（BIZ-4002/数据面 OpenAI 错误体未包装/Zone-Trace-Id 头）。
> **剩余测试迁移清单**（备份 /tmp/zone-llm-gateway-backup-20261122-203150.tar.gz，已解压 /tmp/old-tests/）：
> - core 治理 11 文件 → service/infra 测试（对 domain 接口 mock 重写）：QuotaServiceTest→QuotaUsageRepositoryImplTest、RateLimiterTest→RateLimitRepositoryImplTest、GovernanceServicesTest→Blacklist/Health ImplTest、AccessChainTest→CredentialGatewayImplTest、FailoverEngineTest/GatewayPipelineTest→DataPlanePipelineServiceTest、MeterAndAggregationTest、AlertAndConfigTest、ProviderResolverTest（解析语义已并入 engine，断言并入 pipeline 测试）
> - admin 控制器 7 文件 → 对应 AppService 测试（mock 仓储）：RouteControllerTest/AppRouteBindingTest/ListPaginationTest/ProviderControllerTest/AuditApiKeyMaskTest（切面审计脱敏）
> - 集成 2 文件 → bootstrap 测试：DataPlaneIntegrationTest + IntegrationTestApp（全上下文 + 真实 MySQL）

- [x] 7.1 单测与集成基线：92 单测 + 7 集成全量迁移后 `mvn clean test` 绿，覆盖率不低于现状（common 95%/core 76.8%/upstream 88.9% 口径按新模块统计记录）
- [x] 7.2 e2e 七步真实链路复跑：`bash scripts/start.sh` 启动（自动 source 根 `.env`）+ 控制台 `pnpm dev`，七步链路与签发→调用→统计闭环通过
- [x] 7.3 压测复测：k6 脚本 8,880 并发流零丢帧基线复现，SSE 帧序列与响应头行为与基线一致；结果记入变更 verification.md
- [x] 7.4 契约逐项验收：对照 specs/admin-api-contract 六条 Requirement 逐 Scenario 验证（返回体外壳/错误码/类别保持/Zone-Trace-Id 头/Knife4j/契约面隔离），结果记入 verification.md
- [x] 7.5 文档回填：AGENTS.md 存根速览更新（模块结构、启动方式不变备注）、总纲第十节变更记录补一行（无端口/中间件变更）、zone-boot-template 派生检查清单逐项勾选（手册 §9，端口项标注「沿用已登记 8215」）

## Workflow follow-up（归档阶段，非本变更跟踪范围）

- 变更验收通过后走 /openspec-verify-change 复核 → /openspec-archive-change 归档（specs/admin-api-contract 落地 openspec/specs/）
- 若期间新增在途行为变更（如 playground、计费），须基于六模块新结构 propose，不得再在旧结构上叠加
