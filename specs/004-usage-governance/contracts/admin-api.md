# Contract Delta: 管理面 `/api/admin/v1`（批 3a）

**Base envelope**: `ZoneResult{success, code:"200"|BIZ-*, message, data}`（既有，不破坏）
**Auth**: 全部 `@ZoneSignCheck`（类级）+ 登录态 + `@RequireRole` 标注；可见性按批 2 角色矩阵（下表 R 列：`PA`=平台管理员，`TA`=团队管理员（本团队），`M`=成员（本人），`RO`=只读角色按矩阵对应读位）
**Protocol**: 动作式 POST；Req extends BaseRequest（stamp 字段随签名注入）；出参 Res 化（无实体/Map/Void）

## 1. 报表与分摊（StatsController 扩面）

| 端点 | 角色 | 请求 | 响应 data |
|---|---|---|---|
| `POST /stats/by-team` | PA（TA/RO 限本团队，越权 BIZ-4003） | `RangeReq{from,to}` | `List<GroupRowRes>`（行=团队） |
| `POST /stats/by-member` | PA；TA 本团队成员 | `RangeReq` + `teamId?` | `List<MemberUsageRowRes>{memberId,name,employeeNo?,teamCount,requestCount,successCount,totalTokens,cost,ratio}` |
| `POST /stats/by-key` | PA；TA/本人按范围过滤 | `KeyStatsPageReq{from,to,memberId?,appId?,page,size}` | `PageRes<KeyUsageRowRes>{keyId,keyName,maskedPrefix,memberId,memberName,appId,appName,requestCount,successCount,totalTokens,cost,qpmLimit?,concurrencyLimit?,dailyTokenQuota?,todayTokens,status}` |
| `POST /stats/allocation` | PA；TA 本团队 | `AllocationReq{from,to,groupBy:TEAM|APP|MEMBER,includeZero?:boolean,page,size}` | `AllocationRes{rows:List<AllocationRowRes>{targetId,targetName,parentName?,requestCount,totalTokens,cost,ratio},unattributed:AllocationRowRes,total:AllocationRowRes}` |
| `GET /stats/allocation/export.csv?from&to&groupBy` | PA；TA 本团队（**GET 白名单 +1**，POJO 绑定 `@ParameterObject`） | query | `ResponseEntity<byte[]>`（行集/合计与页面一致，含未归因行） |

- `GroupRowRes`（既有）渠道维度语义修正：`name` 恒为渠道自身名（重名 `name(code)`），**不再发生应用名替换**（US5/D8）；`code` 列补出。
- 未归因桶：`unattributed` 行仅 PA/TA 明细可见；M 角色视图未归因并入 total 不出行（D9）。

## 2. 预算（新 BudgetController，`/api/admin/v1/budgets`）

| 端点 | 角色 | 请求 | 响应 data |
|---|---|---|---|
| `POST /budgets/page` | PA；TA 本团队 | `BudgetPageReq{keyword?,targetType?,page,size}` | `PageRes<BudgetRowRes>{targetType,targetId,targetName,budgetLimit,alertPct,hardStop,monthUsed,ratio,status:NORMAL|WATCH|OVER,month}` |
| `POST /budgets/save` | PA；TA 限本团队对象 | `BudgetSaveReq{targetType:TEAM|APP,targetId,budgetLimit?,alertPct?,hardStop?}`（null=保持现值；budgetLimit 传 `-1` 显式解限） | `BudgetRes`（保存后回显含最新状态灯） |
| `POST /budgets/status` | PA；TA 本团队 | `RangeReq?`（缺省当月） | `BudgetStatusSummaryRes{watchCount,overCount,items:List<BudgetRowRes>}`（总览页预算条数据源） |

校验（BIZ-7008）：`1 ≤ alertPct ≤ 100`；`budgetLimit > 0` 或解限哨兵；**hardStop=true 要求有效 budgetLimit**。

## 3. 密钥限额（并入 Keys 面，不立新端点族）

- `POST /apps/keys/create` / `POST /keys/update` 增量字段：`qpmLimit?/concurrencyLimit?/dailyTokenQuota?`（null=不设/保持；`0`=显式清除=不设）。非法值 BIZ-7009；出参 `ApiKeyRes` 补三字段 + `todayTokens`。
- 成员自助（Portal）：本人密钥可编辑限额；管理员全量。范围校验同 Keys 现行。

## 4. 成员/门户视图扩展（既有端点增量字段）

- `GET /auth/me` 不变。`POST /portal/overview`（批 2）响应补 `myUsage{monthCost,monthTokens,keyCount}` 与逐钥限额/今日用量（复用 KeyUsageRowRes）。
- `POST /members/detail`（批 2）补 `usageSummary:AllocationRowRes` + `keys:List<KeyUsageRowRes>`（管理员看任意成员，D10）。

## 5. 兼容与登记

- 存量端点零破坏；新端点全部纳入 Knife4j 分组（@Tag「用量治理」+ @Operation/@Schema 中文，javadoc 基线同批 2）。
- docs/错误码登记.md 同步 BIZ-7008/7009；GET 白名单登记 +`/stats/allocation/export.csv`。
- 前端：client.ts 新调用全签名走既有通道；CSV 用批 2 `downloadFile` 助手。
