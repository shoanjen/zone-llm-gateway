# Implementation Plan: 管理操作审计（批 4）

**Branch**: `006-operation-audit` | **Date**: 2026-12-22 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/006-operation-audit/spec.md`

## Summary

复活惰性 `@Audited` 注解：web 切面环绕拦截（成功/异常双录、掩码、截断、trace/ip/真实操作者）→ `AuditSink` domain 端口 → infra **MeterCollector 同构**的有界队列微批落 `gw_admin_audit`（只增表，丢弃计数进监控快照）。认证事件显式发射（口令不入序列化路径）；批 2/3a 未标注端点补齐 + **覆盖对账测试**防退化；审计页（PA/RO）筛选/明细/CSV 导出（GET 白名单 +1）；保留期默认 180 天周期清理。数据面零变化。

**Technical Approach**（详 research.md D1–D9）：V6 迁移；`AuditMasker` 字段名黑名单+值形态双层；`ActorContextHolder`/系统身份；`llm-gateway.audit.*` 配置块（Metering 同构）；查询三端点动作式 POST + 导出 GET。

## Technical Context

**Language/Version**: Java 21 + React 18/TS（同项目）

**Primary Dependencies**: 无新增（Spring AOP/调度/MyBatis-Plus/fastjson2/antd 均既有）

**Storage**: MySQL `gw_admin_audit` 新表（V6）· Redis 不涉及（计数在内存+快照）

**Testing**: JUnit5+Mockito+ArchUnit 七条+集成（隔离 `-Dgw.it.db-name=zone_llm_gateway_test_b4 -Dgw.it.redis-db=13`，禁虚拟线程）· e2e +第 13 段 · vitest

**Target Platform**: 同项目（8215/5209）

**Performance Goals**: 写路径 p95 增幅 <10%（异步化保证，SC-004）；10 万行筛选 ≤2s（索引 + 跨度上限 92 天）

**Constraints**: 只增不改不删；秘密零出现（双层掩码）；enabled 可整体退位；GET 白名单仅 +`/audit/export.csv`；无新端口/密钥/中间件

**Scale/Scope**: 4 故事；新表 1 + 配置块 1 + 端口 1 + 切面/Recorder/Masker/QueryService/Controller/页面各 1 + 存量 24 标注复活 + ~31 新标注；迁移 V6（IT 九清单同步）

## Project Structure

### Documentation (this feature)

```text
specs/006-operation-audit/
├── spec.md · research.md · data-model.md · plan.md · quickstart.md
├── contracts/admin-api.md
├── checklists/requirements.md
└── tasks.md
```

### Source Code (repository root)

```text
server/
├── zone-llm-gateway-domain/
│   └── gateway/AuditSink.java                    # 新端口（record(entry)/droppedCount()）
│   └── valueobject/AuditEntry.java               # 新（不可变 record：actor/action/resource/summary/result/code/trace/ip）
├── zone-llm-gateway-common/
│   └── config/GatewayProperties.java             # 触（Audit 配置块）
├── zone-llm-gateway-infrastructure/
│   ├── audit/AuditRecorderImpl.java              # 新（有界队列+微批+丢弃计数，MeterCollector 同构）
│   ├── audit/AuditMasker.java                    # 新（黑名单+形态双层+截断，JsonUtil 收口）
│   ├── persistence/dataobject/GwAdminAuditDO.java + mapper/ + translator/   # 新（规则 7 后缀）
│   └── persistence/repository/AdminAuditRepositoryImpl.java                 # 新（batchInsert/pageByFilter/countOlder/deleteOlderBatch）
├── zone-llm-gateway-domain/
│   └── repository/AdminAuditRepository.java      # 新接口
├── zone-llm-gateway-service/
│   ├── service/AuditQueryService.java + impl     # 新（page/detail/exportCsv，guard 射程）
│   ├── service/impl/AdminAuthAppServiceImpl.java # 触（D4 认证事件显式发射：成功/失败/锁定/登出/踢线）
│   └── service/impl/MonitorAppServiceImpl.java   # 触（快照 +droppedAudits）
├── zone-llm-gateway-web/
│   ├── audit/AuditAspect.java                    # 新（环绕 @Audited：成功/异常双录、截断、actor/ip/trace）
│   └── controller/AuditController.java           # 新（/audit/page|detail + /audit/export.csv GET 白名单）
├── zone-llm-gateway-bootstrap/
│   ├── resources/db/migration/V6__operation_audit.sql
│   ├── job/AuditRetentionJob.java                # 新（@Scheduled 每日批删过期 + 运行日志）
│   └── src/test/**/integration/*.java            # 触（九清单 +V6）
└── 各既有控制器                                  # 触（批 2/3a 端点补 @Audited ~31 处）

web/src/
├── pages/Audit.tsx + Audit.test.tsx              # 新（筛选/列表/明细弹层/导出）
├── api/client.ts                                 # 触
└── components/Shell.tsx                          # 触（菜单：平台管理员/只读可见「操作审计」）

prototype/pages/audit.html                        # 新（v6 定稿先行）
scripts/e2e.sh                                    # 触（第 13 段）
docs/错误码登记.md · docs/部署指南.md · AGENTS.md · CHANGELOG.md
```

**Structure Decision**: 端口/实现分层严格贴 ArchUnit：`AuditSink/AuditEntry` 入 domain（框架纯净），队列/表/掩码入 infra，查询服务入 service(.impl)，切面与控制器入 web（web 是 @Audited 宿主，且既有审计注解本就在 web/audit）。认证事件在 service 显式发射经端口，不经切面——避免口令进序列化。

## Constitution / Governance Check

- [x] 无新端口/密钥/中间件；Redis 不涉 ✅
- [x] fastjson2/JsonUtil 收口（Masker 内）；无 jackson ✅
- [x] ArchUnit 七条：domain 无框架、web/service 不触 domain.repository 越界（查询走 AuditQueryService→AdminAuditRepository 接口）、`GwAdminAuditDO` 后缀（规则 7）✅
- [x] 管理面契约：动作式 POST；GET 白名单 +1 仅 `/audit/export.csv`（@ParameterObject+ResponseEntity<byte[]>，既有形态复刻）；ZoneResult/BIZ 码；可见性 PA/RO（@RequireRole）✅
- [x] 明文红线：掩码双层 + 登录类端点不入切面序列化路径（FR-003/SC-002）✅
- [x] 定时作业复刻既有模式（同步/夜间重算同款 @Scheduled + 开关化）✅
- [x] IT 九清单 +V6（批 3a 教训强制）✅
- [x] 前端原型先行 + 1:1 + vitest + 菜单角色矩阵扩展（RO 兑现「审计岗」定位）✅
- [x] 数据面 `/v1` 零变化 ✅

**违规判定：零违例。**

## Complexity Tracking

不适用。
