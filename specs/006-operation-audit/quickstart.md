# Quickstart: 批 4 操作审计验证指引

**前提**：同批 3a（JDK21/Maven/Node+pnpm/MySQL root/rootroot/Redis）；隔离库 `zone_llm_gateway_test_b4`/Redis db 13；dev 口令 admin123。

## 0. 构建与基线

```bash
cd server && mvn clean test -Dgw.it.db-name=zone_llm_gateway_test_b4 -Dgw.it.redis-db=13
cd web && pnpm test && pnpm tsc -b && pnpm build
```
**预期**：批 3b 收口基线全绿 + 本批新增全绿；ArchUnit 七条（含 GwAdminAuditDO 规则 7）。

## 1. 迁移与配置

```bash
bash scripts/start.sh
mysql -uroot -prootroot zone_llm_gateway -e "SHOW CREATE TABLE gw_admin_audit\G SHOW INDEX FROM gw_admin_audit"
mysql -uroot -prootroot zone_llm_gateway -e "SELECT version,success FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 1"  # =6
```

## 2. 台账捕获与掩码（US1）

1. 登录 → 建项目 → `SELECT action,actor_name,result,summary FROM gw_admin_audit ORDER BY id DESC LIMIT 3`：create_app 命中、actor=admin、result=OK。
2. 故意失败：`POST /channels/delete` 传被引用渠道 → 审计 result=FAIL + code=BIZ-*，业务响应原样拒绝。
3. 签发密钥 → 全表扫 `summary LIKE '%sk-llm-%'` 且不含 `…` 掩码形态的完整 32hex：**0 命中**（SC-002 红线）。
4. 改渠道凭据 → summary 中 credential/password 类字段值=`••••`。
5. `GET /monitor/snapshot` 见 `droppedAudits:0`；停 MySQL 外置（可临时 `SET GLOBAL read_only` 模拟或改错 audit.enabled 反例）→ 业务写仍成功、droppedAudits 增长（FR-004）。

## 3. 查询页与导出（US2，浏览器 5209）

- 登录 → 侧栏「操作审计」（**普通成员/团队管理员菜单不可见**，只读角色可见——RO 账号造一个测）
- 筛选：操作者=admin×结果=失败×近 7 天 → 命中 §2.2；点开明细见 traceId 与掩码摘要
- 导出 CSV → 行数=页面 total；文件 BOM 前缀；秘密字段同样掩码
- 任何角色无「删除/编辑」入口（FR-002 肉眼确认）

## 4. 覆盖对账与保留期（US3）

```bash
cd server && mvn -q -pl zone-llm-gateway-web -am test -Dtest=AuditCoverageTest
# 故意给某新写端点去掉 @Audited → 测试红并点名 → 恢复
mysql -uroot -prootroot zone_llm_gateway -e "INSERT INTO gw_admin_audit (created_at,actor_name,actor_kind,action,resource_type,result) VALUES (NOW()-INTERVAL 200 DAY,'admin','MEMBER','create_app','app','OK')"
# 把 retention-days 调小（或等作业窗口），触发清理 → 200 天前那条被删、新记录保留、运行日志有删除条数
```

## 5. 认证事件（US4）

- 正确口令登录 → login OK 条目；错误×5 → login FAIL×5 + 末条触发锁定标记；二次浏览器同账号登录踢旧 → session_revoked 条目；全程 `grep -i password gw_admin_audit` 零命中。

## 6. e2e 与走查留痕

```bash
ADMIN_PASSWORD=admin123 bash scripts/e2e.sh   # 含新增第 13 段（改配置→查审计命中→零秘密）
```
浏览器全流程截图归档 `.superpowers/sdd/2026-12-22-operation-audit/`；SC-004 对照：开启前后各打 20 次管理写操作 p95 差异 <10%。

## 验收对照

| spec | 判据 | 手段 |
|---|---|---|
| SC-001/FR-011 | 覆盖 100% 对账 | §4 测试 |
| SC-002 | 秘密零出现 | §2.3/§5 grep |
| SC-003 | ≤3 次交互定位 | §3 走查 |
| SC-004 | p95 <10% 增幅 | §6 |
| SC-005 | 故障不拖垮+计数 | §2.5 |
| SC-006 | 10万行 ≤2s + 导出一致 | §3（造数） |
| SC-007 | 清理不误伤 | §4 |

**清理**：DROP `zone_llm_gateway_test_b4`、redis db13 FLUSHDB、临时实例停机；dev 库造的高龄审计行手删。
