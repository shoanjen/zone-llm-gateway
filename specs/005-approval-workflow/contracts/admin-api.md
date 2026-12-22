# Contract Delta: 管理面 `/api/admin/v1`（批 3b 审批流）

**Base envelope**: `ZoneResult{success, code:"200"|BIZ-*, message, data}`（既有）
**Auth**: 全 `@ZoneSignCheck(requireLogin=true)` + 登录态 + `@RequireRole`；审批台角色 `PA/TA/RO`，`apps/approval-policy` 仅 `PA/TA`
**Protocol**: 动作式 POST；Req extends BaseRequest + @Valid；出参 Res 化（无实体/Map/Void）；写端点 `@Audited`

## 1. 审批台（新 ApprovalController `/approvals`）

| 端点 | 角色 | 请求 | 响应 data |
|---|---|---|---|
| `POST /approvals/page` | PA/TA/RO | `ApprovalPageReq{type?,appId?,status?(默认PENDING),page,size}` | `PageRes<ApprovalRowRes>`（范围按角色过滤） |
| `POST /approvals/approve` | PA/TA（限本团队） | `ApprovalActReq{id}` | `ApprovalRowRes`（含生效结果标记；KEY_ISSUE→待领取） |
| `POST /approvals/reject` | PA/TA（限本团队） | `ApprovalRejectReq{id, reason @NotBlank ≤256}` | `ApprovalRowRes` |
| `POST /approvals/pending-count` | PA/TA/RO | `-` | `PendingCountRes{count}`（顶栏徽标源） |

```jsonc
// ApprovalRowRes
{
  "id": 12, "type": "KEY_ISSUE",            // KEY_ISSUE | QUOTA_INCREASE
  "appId": 2, "appName": "示例应用", "teamId": 1,
  "applicantMemberId": 7, "applicantName": "爱丽丝",
  "status": "PENDING",                        // PENDING/APPROVED/REJECTED/CANCELLED/EXPIRED
  "claimed": false,                           // 接入明文是否已领取
  "payload": { "name": "ci-bot", "qpmLimit": 10 }, // 载荷回显（提额含 field/currentValue/desiredValue/reason）
  "approverMemberId": null, "approverName": null,
  "decidedAt": null, "rejectReason": null,
  "createdAt": "2026-12-22T21:00:00"
}
```

- 越权处理他人团队申请 → BIZ-4003；对非 PENDING 执行 approve/reject → BIZ-7010；并发双批仅一次生效（CAS），后到返回终态不报错但 `data` 反映真实状态
- `RO` 只读：page/count 可用，approve/reject 被 `@RequireRole` 拒（不含 RO）

## 2. 门槛配置（AppController 扩面）

| 端点 | 角色 | 请求 | 响应 |
|---|---|---|---|
| `POST /apps/approval-policy` | PA/TA（限本团队） | `AppApprovalPolicyReq{appId, keyIssue?, quotaIncrease?}`（null=保持） | `AppRes`（回显含两门槛 + 现值） |

## 3. 提额申请提交（申请人自助，挂 `/approvals`）

| 端点 | 角色 | 请求 | 响应 |
|---|---|---|---|
| `POST /approvals/quota-submit` | MEMBER/TA/PA | `QuotaSubmitReq{appId, field(MONTHLY_QUOTA/DAILY_QUOTA/BUDGET), desiredValue, reason ≤256}` | `ApprovalRowRes`（status=PENDING） |

- 服务端读现值入 payload；`desiredValue ≤ 现值`/非法 → BIZ-4001；同申请人同项目同字段在途重复 → BIZ-7010 或去重提示（返回既有 PENDING 单）
- 说明：提额**提交**是申请人动作（非门槛门控——门槛仅决定「自助签发/配额编辑是否需批准」，提额本就是申请通道）；`approval_quota_increase=0` 时管理员仍可直接 `/apps/update` 改配额，提额申请供成员自助走批

## 4. 兼容与登记

- 存量端点零破坏；新端点纳入 Knife4j「审批」分组（@Tag + @Operation/@Schema，javadoc 基线同批 3a）
- docs/错误码登记.md +`BIZ-7010 APPROVAL_STATE_INVALID`
- GET 白名单本批 **无新增**（pending-count 走 POST 动作式）
- 前端 `client.ts` 新调用全签名走既有通道
