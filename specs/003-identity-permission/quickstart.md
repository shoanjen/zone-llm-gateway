# Phase 1 Quickstart: 批 2 验证指南

> 前置：批 1 基线可用（`bash scripts/start.sh` 起 8215；`cd web && pnpm dev` 起 5209；根 `.env` 凭据）。集成测试隔离参数本批用 `-Dgw.it.db-name=zone_llm_gateway_test_b2 -Dgw.it.redis-db=11`（并行会话错开）。真实身份源联调需部署方自备飞书/企微/钉钉开放平台凭据（可选场景）。

## 场景 1：全新安装向导闭环（US4 / SC-001）

```bash
# 1. 干净库启动（不设 LLM_GW_ADMIN_*）
mysql -uroot -prootroot -e "CREATE DATABASE IF NOT EXISTS zone_llm_gateway_fresh"
# 以 spring.datasource 指向 fresh 库启动后端（Flyway V1→V3 全量执行）
```
1. 打开控制台 → 自动进入 `/setup`（initialized=false）；
2. 步骤 1 建超管（如 `admin`/口令）→ 即时进入登录态；
3. 步骤 2 跳过身份源 → 进入控制台；建团队/项目/签发密钥全链可用；
4. 断言：`GET /setup/status` → initialized=true；再访 `/setup` → 跳 `/login`；直接裸调 `POST /setup/admin`（带签名）→ BIZ-7007；
5. 重启进程 → 无向导；改密后重启不被环境变量覆盖（既有行为保持）。

## 场景 2：存量升级无损（US1 / FR-035 / SC-005）

```bash
# 在批 1 数据库副本上启动新版本（V3 迁移执行）
```
断言：原管理员可直接登录（用户名密码不变，`/auth/me` 带 globalRole=PLATFORM_ADMIN）；存量应用全部在「默认团队」下且密钥调用成功（对照升级前 trace）；`ownerDisplay` 显示存量手填文本；数据面 OpenAI 回归（e2e 九步）全绿。

## 场景 3：RBAC 权限矩阵（US3 / SC-007）

以平台管理员建：团队 T1/T2、成员 A（T1 TEAM_ADMIN）、成员 B（T1 MEMBER）、只读 R。逐项：

| 操作 | A | B | R |
|------|---|---|---|
| 停用 T1 内成员/项目 | 200 | BIZ-4003 | BIZ-4003 |
| 动 T2 资源 / 渠道配置 | BIZ-4003 | BIZ-4003 | BIZ-4003 |
| 门户签发密钥（T1 项目） | 200 | 200 | BIZ-4003 |
| 看全平台统计 | BIZ-4003 | BIZ-4003 | 200 |
| `/members/page` | 200（本团队） | BIZ-4003 | BIZ-4003 |

会话策略：yml `multi-device: false` 时 A 在双浏览器先后登录 → 前会话 401；改 `true` 重启后并存。

## 场景 4：成员全生命周期与级联（US2 / SC-003）

1. 建成员 C（LOCAL）→ C 登录门户签发密钥 → 数据面调用成功；
2. 平台管理员停用 C → 确认弹层计数正确 → C 密钥数据面立即 401（≤1s）、C 控制台会话 401；
3. 启用 C → 密钥仍停用 → 移交给 A → A 可管理、历史用量归属 C；
4. 试图停用唯一平台管理员 → BIZ-7005。

## 场景 5：分页不限量（US1 / FR-005 / SC-006）

脚本造 501+ 项目、201+ 密钥 → 前端逐页浏览到末页计数正确；`POST /apps/page {size:1000}` 单页可取 1000 条（钳制新上限）；渠道/模型/路由行为与今日一致（不回归）。

## 场景 6：通讯录同步与账号合并（US6/US7 / SC-004，可选外部凭据）

1. 身份源页配置飞书（或 stub 集成测试替代）→「测试连接」ok → 立即同步 → 报告计数与外部组织一致；团队=部门、成员入队；
2. 外部移除一名成员 → 再同步 → 该成员停用、密钥停用（keys_disabled 计数）；
3. 同一手机号成员先本地建、后飞书登录 → 进同一档案（用量合并）；冲突脏数据（同手机号两条成员）→ 登录被拒 BIZ-7006 文案提示管理员裁决；
4. 外部凭据置错 → 同步 FAILED 报告、既有数据不变；登录页该源按钮消失、本地登录仍可用（FR-021）。

## 场景 7：回归与门禁

```bash
cd server && mvn clean test   # 全绿（含新 ArchUnit 七条；集成段带隔离参数、禁虚拟线程）
cd web && pnpm test && pnpm build   # vitest 全绿 + tsc 零错
bash scripts/e2e.sh           # 九步全过 + 新增：向导冷启段（fresh 库）、RBAC 403 矩阵段、门户签发+数据面调用段
```

数据面逐字段回归：e2e 断言非流式键集/流式帧与 usage/[DONE]/错误体/`X-Gw-Trace-Id` 与批 1 基线一致（SC-008）。
