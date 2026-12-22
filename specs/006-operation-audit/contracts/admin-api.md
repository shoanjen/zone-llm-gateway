# Contract Delta: 管理面 `/api/admin/v1`（批 4 操作审计）

**Base envelope / Auth / Protocol**: 同既有基线（ZoneResult + `@ZoneSignCheck(requireLogin=true)` + 动作式 POST + Res 化）。
**可见性**：三端点均 `@RequireRole({PLATFORM_ADMIN, READ_ONLY})`——团队管理员/成员拒绝（BIZ-4003），兑现只读角色「财务/审计岗」定位。

## 1. 审计查询（新 AuditController `/audit`）

| 端点 | 方法 | 请求 | 响应 data |
|---|---|---|---|
| `/audit/page` | POST | `AuditPageReq{from?, to?(缺省近7天；跨度≤92天→BIZ-4001), actorMemberId?, action?, resourceType?, resourceId?, result?(OK/FAIL), keyword?, page, size(钳100)}` | `PageRes<AuditRowRes>`（时间倒序、id 次键） |
| `/audit/detail` | POST | `IdReq{id}` | `AuditDetailRes`（含完整 summary、trace/req/ip） |
| `/audit/export.csv` | **GET（白名单 +1）** | `@ParameterObject AuditPageReq` 同参数 | `ResponseEntity<byte[]>`（BOM；行集=页面口径；行数上限护栏默认 50,000，超限提示缩范围） |

```jsonc
// AuditRowRes
{
  "id": 10241, "createdAt": "2026-12-22T21:03:11.482",
  "actorMemberId": 7, "actorName": "admin", "actorKind": "MEMBER",   // MEMBER | SYSTEM
  "action": "update_key_status", "resourceType": "api_key", "resourceId": "9",
  "summaryBrief": "{\"status\":0}…",                                  // 掩码后首行摘要
  "result": "OK", "code": null, "clientIp": "127.0.0.1",
  "traceId": "01MAF4…"                                                 // 明细另含 reqId
}
```

- 明细附提示字段 `platformTraceHint`：原文超出摘要时按 traceId 到日志平台互查（分域裁决的产品化表达）

## 2. 既有端点变化

- **`@Audited` 补齐**：批 2/3a 五控制器（teams/members/identity-sources/budgets/portal-keys 等）与批 3b 审批端点全部写操作加标注（action 命名沿用 `update_key_limit` 式小写下划线域）；纯读端点入覆盖对账白名单
- **Monitor 快照**（`/monitor/snapshot`）响应 +`droppedAudits`（审计丢弃计数，FR-004 可观测面）
- 数据面 `/v1/**`：**零变化**
- 配置面：`llm-gateway.audit.{enabled, retention-days, queue-capacity, batch-size, flush-interval-ms, summary-max-chars}`（dev/test 显式、prod 可关 enabled；无需环境变量）

## 3. 登记联动

- docs/错误码登记.md：本批无新 BIZ 码（复用 4001/4003/4004）；GET 白名单清单 +`/audit/export.csv`
- CHANGELOG：Unreleased 追加批 4 段
- 保留期运行日志：清理条数走 ZoneLog（非审计自噬）

## 4. 不变式（契约级承诺）

- 无任何修改/删除审计的端点存在（FR-002，AuditCoverageTest 反向断言：不存在非 POST 查询之外的写路径指向 audit 域）
- 查询/导出自身不产生审计条目（detail/page 为只读；**export 例外留一条 `export_audit_log`**——拉台账动作本身留痕，spec edge 已裁）
