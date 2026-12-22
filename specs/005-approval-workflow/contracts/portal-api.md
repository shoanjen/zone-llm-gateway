# Contract Delta: 门户 `/api/admin/v1/portal`（批 3b 审批流）

门户是**申请人视角**（成员自助），与审批台（管理面，见 admin-api.md）区分。全部 `@ZoneSignCheck(requireLogin=true)`，角色含 `MEMBER`（沿用批 2 门户边界）。

## 1. 签发分流（改造既有端点，向后兼容）

| 端点 | 变更 |
|---|---|
| `POST /portal/keys/issue` | 请求体不变（appId/name/owner/routeId/expireAt/限额）。**响应体改为判别式 `IssueOutcomeRes`**：门槛关→`{"mode":"ISSUED","key":{...原 KeyIssuedRes}}`（等价旧行为）；门槛开→`{"mode":"REQUEST","requestId":12,"message":"已提交接入申请，待审批"}`（不返回明文） |

- 兼容：老客户端若按旧结构读 `data.plaintext` —— 现包在 `data.key.plaintext`；前端门户/KeysDrawer 需按 mode 分岔（本批同步改）；e2e/批 2 门户测试断言同步（签发即时路径断 `mode=ISSUED`）

## 2. 我的申请（新增，申请人自助）

| 端点 | 请求 | 响应 data |
|---|---|---|
| `POST /portal/approvals/mine` | `MyApprovalsReq{page,size}` | `PageRes<ApprovalRowRes>`（仅本人申请） |
| `POST /portal/approvals/cancel` | `ApprovalActReq{id}` | `ApprovalRowRes`（本人 PENDING→CANCELLED） |
| `POST /portal/approvals/claim` | `ApprovalActReq{id}` | `KeyIssuedRes`（一次性明文；仅本人 KEY_ISSUE 且 APPROVED 且 claimed=0 且未过期；否则 BIZ-7010） |

- `claim` 领取即签发（D2）：服务端此刻执行 `issueKey`（归属=本人），明文一次性返回并置 `claimed=1`；重复领取返回仅掩码（`claimed=true` 后再领 → BIZ-7010）
- 领取时校验项目可用（未停用/未删）——否则拒绝并提示（edge）

## 3. 门户概览提示（既有端点扩字段，可选）

- `POST /portal/overview` 响应可增 `pendingRequests`（本人待批数）与 `claimableKeys`（已批未领数），门户首屏提示「N 条申请待处理 / M 把密钥待领取」

## 4. 非变化

- 数据面 `/v1/**` 零变化（签发是管理面动作；本批不触 `/v1`）
- 门槛关闭的项目门户签发 → `mode=ISSUED` 等价批 2/3a 现行为
