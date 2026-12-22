# Quickstart: 批 3b 审批流验证指引

**前提**：JDK21/Maven/Node20+pnpm9；MySQL 3306（root/rootroot）、Redis 6379；根 `.env` 齐（zhipu key）；**dev 管理员口令=admin123**（Login.tsx 批 1 种子约定）。隔离库 `zone_llm_gateway_test_b3b`/Redis db12。

## 0. 构建与测试基线

```bash
cd server && mvn clean test -Dgw.it.db-name=zone_llm_gateway_test_b3b -Dgw.it.redis-db=12   # 批3a 基线 470 + 本批新增，须禁虚拟线程（surefire 已配）
cd web && pnpm test && pnpm tsc -b && pnpm build
```
**预期**：后端全绿（ArchUnit 七条）；前端绿、零类型错、build 过。**门槛默认关＝既有签发/门户测试原样通过（SC-002 红线）**。

## 1. 迁移

```bash
bash scripts/start.sh
mysql -uroot -prootroot zone_llm_gateway -e "SELECT version,success FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 1"  # =5
mysql -uroot -prootroot zone_llm_gateway -e "SHOW COLUMNS FROM gw_app LIKE 'approval%'; SHOW TABLES LIKE 'gw_approval_request'"
```
**预期**：V5 落库（申请单表 + uk_pending + 两门槛列）。

## 2. 接入申请闭环（US1）

1. 建成员 M（普通成员）入团队 T；项目 P 属 T。管理员设门槛：`POST /apps/approval-policy {appId:P, keyIssue:true}`
2. M 登录门户 → 在 P 申请签发（填名称/限额）→ **响应 `mode=REQUEST`、无明文**；M「我的申请」见 PENDING
3. T 的团队管理员登录 → 审批台 `POST /approvals/page` 见该待批 → `POST /approvals/approve {id}` → 状态 APPROVED
4. M「我的申请」点领取 → `POST /portal/approvals/claim {id}` → **一次性返回明文**；用该明文实调 `POST /v1/chat/completions` 成功（闭环证明密钥真可用）
5. 再次领取 → BIZ-7010（仅掩码）
6. 对照：未设门槛的项目 Q 签发 → 仍 `mode=ISSUED` 即时返回明文

## 3. 提额申请闭环（US2）

```bash
# 现值读回，提交提额
POST /approvals/quota-submit {appId:P, field:"MONTHLY_QUOTA", desiredValue:3000000, reason:"新业务"} → PENDING
# 审批通过
POST /approvals/approve {id}
# 校验生效
mysql -uroot -prootroot zone_llm_gateway -e "SELECT monthly_token_quota FROM gw_app WHERE id=P"  # =3000000
```
- 驳回态：另提一条 → `POST /approvals/reject {id, reason:"暂缓"}` → 配额保持原值、状态 REJECTED 附理由
- `desiredValue ≤ 现值` → BIZ-4001

## 4. 门槛切换与并发幂等（US3 + SC-004）

- 门槛开→关：在途 PENDING 申请仍在审批台可处理（不丢失/不自动通过）
- 并发双批同一 id（两终端）：仅一次生效；第二次返回终态、无第二把密钥/无双改配额（`SELECT COUNT(*) FROM gw_api_key WHERE app_id=P` 增量核对）

## 5. 越权矩阵（FR-007）

- 团队管理员 A（管 T1）尝试 approve/reject T2 的申请 → BIZ-4003
- M（普通成员）直接调 `POST /approvals/approve` → 角色拒绝（审批台角色不含 MEMBER）
- RO（只读）可 page/count，approve/reject 被拒

## 6. 站内徽标 + 审批台 UI（US4，浏览器 5209，admin/admin123）

- 造 3 条待批 → 团队管理员进控制台，顶栏待批徽标显示 3；逐个批准/驳回后 ≤ 一次刷新回落至 0（无待批时不显示）
- 门户「我的申请」Tab 状态流转（待审批→已通过→已领取 / 已驳回带理由）正确
- **注意**：单端互斥会话——e2e 与浏览器走查勿并发登录（会互相踢线，批 3a 实弹教训）

## 7. 验收对照

| spec | 判据 | 手段 |
|---|---|---|
| SC-001 | 领取→/v1 可用 ≤3 屏 / 批准 ≤2 击 | §2 + 浏览器 |
| SC-002 | 门槛关逐字节零变化 | §0 既有 e2e 全链回归 |
| SC-003 | 提额后配额=申请值可归属 | §3 |
| SC-004 | 并发双批生效 1 次 | §4 |
| SC-005 | 500 条列表 ≤2s | 造数翻页计时 |
| SC-006 | 徽标=待批数、处理后回落 | §6 |

**清理**：DROP `zone_llm_gateway_test_b3b`、`redis-cli -n 12 FLUSHDB`、临时实例停机。e2e 每轮新增待批/密钥为开发库脏数据（同批遗留观察，本批不专项清）。
