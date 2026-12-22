# Quickstart: 批 3a 用量治理验证指引

**前提**：JDK 21 / Maven / Node 20 + pnpm 9 / MySQL 3306（root/rootroot）/ Redis 6379；工作区根 `.env` 齐备（zhipu key 等）；无新端口（后端 8215、控制台 dev 5209，验证期可 `-p server.port=8217 -Dfrontend=5211` 错开在跑实例）。

## 0. 构建与测试基线

```bash
cd server && mvn clean test                     # 全绿（批 2 基线 395 + 本批新增）
cd server && mvn verify -Dgw.it.db-name=zone_llm_gateway_test_b3 -Dgw.it.redis-db=11 \
    -Dspring.threads.virtual.enabled=false      # 集成 14+ 例（隔离库，须禁虚拟线程）
cd web && pnpm test && pnpm tsc -b && pnpm build
```

**预期**：ArchUnit 七条过；新类落位零违例；前端零类型错误。

## 1. 启动与迁移

```bash
bash scripts/start.sh                            # 自动 source 根 .env
mysql -uroot -prootroot zone_llm_gateway -e "SHOW INDEX FROM gw_usage_stat_day WHERE Key_name='uk_stat_day'"
```

**预期**：Flyway V4 落库（新列 + 新唯一键 `(stat_date,app_id,alias,channel_id,key_id)`）；启动日志无新增关键字要求；登录控制台正常。

## 2. 归因与报表（US1/US2）

1. 建两个团队 T1/T2、各一项目、各一成员+签发密钥，真实调用 zhipu（非流式+流式各 1）。
2. Stats 页签：团队/成员/密钥/分摊——断言四层数字与下钻一致；`POST /stats/by-key` 返回行含 maskedPrefix 与今日 tokens。
3. 导出：`GET /stats/allocation/export.csv?from&to&groupBy=TEAM`（downloadFile 带签名）——行集与页面 diff 为零，含未归因行与合计。
4. 历史核对：升级前旧行 `key_id=0` 全部并入「未归因」，合计与平台总账差 ≤0.5%。

## 3. 预算（US3）

```bash
# 设项目预算 0.5 元、阈值 80、不开硬停 → 调用至触阈/超支
curl -sX POST localhost:8215/api/admin/v1/budgets/save -H "Zone-Auth-Token: …" -H "Zone-Access-Token: …" \
  -d '{"targetType":"APP","targetId":<id>,"budgetLimit":0.5,"alertPct":80,"hardStop":false, …stamp}'
```

**预期**：预算页与总览条状态灯 NORMAL→WATCH→OVER 流转（≤1 分钟）；超支不拦截；开 `hardStop:true` 后新调用 **403 `budget_exceeded`**（message 点名层级）；提高预算后 ≤1 分钟恢复（save 清缓存路径即时）。流式触闸=首帧前真实 403 JSON（批 0 语义）。非法参数（硬停无预算/阈值越界）= BIZ-7008。

## 4. 密钥限额（US4）

- `POST /keys/update` 设 qpmLimit=5 → 一分钟打 10 次：前 5 后 5 **429 rate_limit_exceeded**（message 点名 key）；不设限额密钥行为回归不变（SC-006）。
- dailyTokenQuota 设小值 → 越界 ≤1 分钟内开始 403 quota_exceeded。
- 门户签发新密钥：表单限额建议值已预填（项目值÷密钥数派生），可改可清空。
- 成员汇总视图：合计=名下密钥求和；管理员 Members 详情同型。

## 5. 统计口径修复（US5）

- 造 id 与应用相同的渠道 → 渠道分布图标签=渠道名（`name(code)` 重名回退），不再出现应用名。
- 有效密钥连打 1000 个随机模型名 → 统计明细新增维度行 **0**（全并 `_unknown` 桶，展开仅一行）；访问行平台侧原别名可查；响应仍 404 model_not_found。
- **重算覆盖实证**：手动触发夜间重算（或改时钟/直调 Job）后再看当日报表——`_unknown` 与归因维度不被打回原形（D7 实弹项）。

## 6. e2e 与浏览器走查

```bash
ADMIN_PASSWORD=… bash scripts/e2e.sh            # 十步原样过 + 新增四段（硬停/密钥限流/别名零增殖/分摊导出 diff）
```

浏览器：Stats 五新签、总览预算条、Portal 限额编辑、Members 用量卡、KeysDrawer 建议值预填——逐项截图存档 `.superpowers/sdd/2026-12-22-usage-governance/`。

## 7. 验收对照

| spec | 判据 | 手段 |
|---|---|---|
| SC-002 | 分摊合计=总账 ±0.5% | §2.4 |
| SC-003 | 灯刷新/变更生效 ≤5min | §3 |
| SC-004/005 | 100% 拒 / 零增殖 | §4/§5 |
| SC-006 | 存量零感知 | §4 回归 + e2e 十步 |
| SC-007/008 | ≤2s / 名称 100% | §2/§5 |

**清理**：验证完 DROP `zone_llm_gateway_test_b3`、Redis db11 FLUSHDB、临时实例停机；生产零残留。
