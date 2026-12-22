# Implementation Plan: 用量治理与成本分摊（批 3a）

**Branch**: `004-usage-governance` | **Date**: 2026-12-22 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/004-usage-governance/spec.md`

## Summary

把「谁花的钱」从估算变成有账可查：用量聚合表扩 密钥/成员 归因维度（D1），统计面新增 团队/成员/密钥 报表与成本分摊（含导出与未归因桶，D2）；预算=日账实读+60s 缓存的软闸（三态状态灯+可配硬停，D3/D5）；公平使用=密钥级 QPM/并发/日 token 三限额（列化属性，Redis 窗口沿用既有、日 token 复用预算 primitives，D4）；顺带修复渠道名错换与随机别名统计行（D7/D8）。零新表、零新端口、零新密钥、零新中间件；默认全关，存量行为零变化。

**Technical Approach**（关键选型，详 [research.md](research.md)）：MySQL 日聚合表为管理报表唯一真源（不依赖日志平台）；预算与密钥日 token 限额共用「`gw_usage_stat_day` SUM + Redis 短缓存」单 primitive，杜绝双记账漂移；QPM/并发第二道闸走既有 Redis 原子窗口 + `LimitSubject(kind,id)` 入参对象化；数据面 OpenAI 兼容错误集内新增 `budget_exceeded(403)`，限额复用 rate 系码 message 点名 scope；Flyway V4 加列换索引，存量不回填。

## Technical Context

**Language/Version**: Java 21（后端六模块）；TypeScript 5 + React 18（web 控制台）

**Primary Dependencies**: Spring Boot 3.5.x · MyBatis-Plus 3.5.12 · fastjson2（禁 jackson）· zone-middleware-suite 1.0.1（ZoneResult/ZoneLog/ZoneRedisTemplate/签名链/`@RequireRole`）· React 18 + Vite 5.4 + antd 5 + ECharts · vitest 2.1.9（web）

**Storage**: MySQL 8.4 共享实例 `zone_llm_gateway`（Flyway V4 增量）· Redis 6379 db4（QPM 窗口/并发槽/预算缓存，无新实例）· ClickHouse 仅平台侧访问行（可选件，管理报表不依赖）

**Testing**: JUnit 5 + Mockito + ArchUnit 七条 + 真实 MySQL/Redis 集成测试（隔离参数 `-Dgw.it.db-name=zone_llm_gateway_test_b3 -Dgw.it.redis-db=11`，禁虚拟线程）· e2e.sh（现十步）· 浏览器走查 · vitest/TL

**Target Platform**: Linux/macOS 单机 jar（8215 数据面+管理面同端口）+ 控制台（dev 5209 / 生产随 jar 静态）

**Project Type**: Web 服务 + SPA 控制台（全栈单仓）

**Performance Goals**: 治理链新增闸为 Redis O(1)×常量（预算=缓存命中/60s 一跳 SUM）；报表 30 天区间 ≤2s（SC-007）；日账行数量级 ×密钥（dev 规模可接受，重算窗口 3 天）

**Constraints**: 无新端口/密钥/中间件；`/v1/**` OpenAI 兼容零破坏（仅增错误码语义）；管理面动作式 POST + Zone-Auth/签名链 + GET 白名单纪律（+1：allocation CSV）；默认全关（存量升级零感知 SC-006）；预算/限额滞后 ≤1 分钟口径文档明示

**Scale/Scope**: 五用户故事；后端约 +6 类新/+18 类触碰，前端约 5 页触碰 + 1 新原型页；迁移 1 个（V4）；错误码 数据面 +1、BIZ +2

## Constitutional Check（项目治理闸：总纲 + zone-coding-standards + 批次惯例）

*GATE: pre-research pass / post-design re-check*

- [x] **端口双重检查**：无新监听产物，复用 5209/8215；总纲第五节无需变更 ✅
- [x] **密钥/凭据**：无新增（预算/限额均为业务配置列） ✅
- [x] **中间件**：MySQL/Redis 复用共享实例（db 名/db4 不变）；Nacos 不触 ✅
- [x] **JSON 栈**：fastjson2 静态调用收口 JsonUtil；无 jackson ✅
- [x] **DDD 六模块 + ArchUnit 七条**：新类落位——`LimitSubject`/预算规则 → domain（valueobject/entity 方法）；仓储扩面与实现 → domain.repository + infra；编排/报表/预算服务 → service.service(.impl)+request/response/converter；Controller → web（Res 化出参、无 entity/Void/裸 Map、guard 射程照批 2 裁决）。规则 3（web/service 不触 `domain.repository**/domain.entity**`）注意：报表 join 全走 domain 仓储接口，Controller 只收值对象/Res ✅（执行期 ArchUnit 首跑复核）
- [x] **管理面契约**：动作式 POST、Req extends BaseRequest + @Valid、GET 白名单仅 +`/stats/allocation/export.csv`、错误码登记 docs/错误码登记.md ✅
- [x] **鉴权链**：新 Controller 类级 `@ZoneSignCheck` + `@RequireRole`（批 2 矩阵）；数据面 `/v1` 不签名 ✅
- [x] **出参/入参纪律**：实体不出 Controller、限额/预算命令对象单参、状态变更返回 Res（无 Void）✅
- [x] **模板结构**：service 接口化 + impl 落 `.impl`、TransactionTemplate 编程式事务、DO `*DO` 后缀、Translator 命名 ✅
- [x] **前端工作流**（owner 固定偏好）：原型先行（`prototype/pages/usage.html` v6 令牌定稿→1:1 还原）；密表宽度纪律；弹窗表单共享 Field + 中文标签英文小注；「功能友好性」自动带出（D6 建议值预填）✅
- [x] **测试全量化**（owner 固定期望）：单测 + 集成（隔离参数）+ e2e 扩步 + 浏览器走查；k6 压测对比延后（批 1 标注仍在）✅
- [x] **OpenAI 生态豁免**：数据面仅增错误码与 429/403 状态语义（批 0 流式状态码工程延续）✅

**违规判定：零违例，无需 Complexity Tracking。**

## Post-Design Re-check（Phase 1 产出后）

- data-model.md 的 V4 列化设计未引入新表 → 不触「禁止另起实例占新端口」与 Flyway 基线纪律（只增不改 V1-V3，批 1 checksum 教训）✅
- contracts 的管理面端点全部 POST + 版本化前缀 `/api/admin/v1` ✅；quickstart 验证链使用既有端口与签名链，无新工具依赖 ✅
- 报表「未归因」桶按 D9 角色裁剪，不破可见性矩阵 ✅

## Project Structure

### Documentation (this feature)

```text
specs/004-usage-governance/
├── plan.md              # 本文件
├── research.md          # Phase 0 ✅（D1–D12）
├── data-model.md        # Phase 1 ✅
├── quickstart.md        # Phase 1 ✅
├── contracts/
│   ├── admin-api.md     # Phase 1 ✅（管理面增量契约）
│   └── data-plane.md    # Phase 1 ✅（数据面语义增量）
├── checklists/requirements.md
└── tasks.md             # Phase 2（/speckit-tasks，本命令不产出）
```

### Source Code (repository root)

```text
server/
├── zone-llm-gateway-domain/            # 触碰+新增
│   └── .../domain/
│       ├── valueobject/LimitSubject.java        # 新（限流主体 kind+id，D4）
│       ├── entity/ApiKey.java                   # 触（三限额字段+谓词方法 withinKeyQpm…）
│       ├── entity/App.java · Team.java          # 触（预算谓词 budgetStateOf）
│       ├── event/UsageRecorded.java             # 触（+ownerMemberId）
│       ├── repository/RateLimitRepository.java  # 触（LimitSubject 化，应用级旧签名收编）
│       ├── repository/UsageStatRepository.java  # 新（日账 SUM/分组查询抽象）
│       └── service/ConcurrencyLimiter.java      # 触（键维度双槽）
├── zone-llm-gateway-infrastructure/
│   ├── .../persistence/dataobject/GwUsageStatDayDO.java · GwApiKeyDO.java · GwAppDO.java · GwTeamDO.java  # 触（列）
│   ├── .../meter/MeterCollector.java            # 触（归因入行 + `_unknown` 保留桶，D7）
│   ├── .../gateway/PlatformAccessQueryImpl.java # 触（重算 GROUP BY +appKeyId + 保留桶归一）
│   ├── .../persistence/repository/UsageStatRepositoryImpl.java · RateLimitRepositoryImpl.java  # 触/新
│   └── .../budget/BudgetUsageCacheImpl.java     # 新（日账 SUM+60s Redis 缓存，D3/D4 共用）
├── zone-llm-gateway-service/
│   ├── .../service/BudgetAdminService.java(+impl)      # 新（预算 CRUD/状态灯派生/硬停判定入口）
│   ├── .../service/StatsService.java(+impl)            # 触（by-team/member/key、allocation、导出）
│   ├── .../service/impl/DataPlanePipelineServiceImpl   # 触（checkGovernance 第二道闸+预算硬停，D4/D5）
│   ├── .../request/ · response/                        # 触/新（Req/Res record，实体不出层）
│   └── .../converter/                                  # 触（Translator 扩列）
├── zone-llm-gateway-web/
│   └── .../controller/StatsController.java · KeysController 面（限额编辑）· BudgetController 或并入 Apps/Teams 面  # 触（@ZoneSignCheck/@RequireRole/@Operation/@Schema 全量）
└── zone-llm-gateway-bootstrap/
    └── src/main/resources/db/migration/V4__usage_governance.sql   # 新

web/src/
├── pages/Stats.tsx（签化改造）· Dashboard.tsx（预算状态条）· Portal.tsx · Members.tsx · Apps.tsx（预算列）  # 触
├── components/keys/KeysDrawer.tsx · 新增 UsageTables/ 若干        # 触/新
├── api/client.ts（新端点+下载）· api/sign.ts（零改）              # 触
└── pages/*.test.tsx + 组件测试                                    # 触/新

prototype/pages/usage.html            # 新（v6 令牌，先定稿）
scripts/e2e.sh                        # 触（+4 段：硬停/密钥限流/别名零增殖/分摊导出 diff）
docs/错误码登记.md · docs/01~03       # 触（登记同步）
```

**Structure Decision**: 沿批 2 全栈单仓布局，无平行新目录；预算端点落 `StatsController` 邻侧新建 `BudgetController`（`/api/admin/v1/budgets/**`），密钥限额并入既有 Keys 面（PATCH 语义走动作式 `POST /keys/update` 字段增量，不另立端点族）。

## Complexity Tracking

无违例，不适用。
