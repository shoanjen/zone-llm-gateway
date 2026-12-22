# 更新日志

本文件格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本遵循语义化。

## [Unreleased]

### 新增（批 3a · 用量治理与成本分摊，specs/004-usage-governance）

- **用量归因**：日聚合表增 `key_id` / `owner_member_id` 事件时刻快照列（Flyway V4，存量行=未归因桶）；夜间重算与实时聚合同维度自愈。统计面新增团队 / 成员 / 密钥维度报表与下钻、成本分摊视图与同口径 CSV 导出（GET 白名单 +1 `/stats/allocation/export.csv`）。
- **预算管控**：团队 / 项目月度金额预算（自然月、告警阈值默认 80%、超预算硬停可配）。告警为**站内三态状态灯**（正常/触阈/超支；通知链路已退役不外发）；硬停命中数据面返回 `403 budget_exceeded`（错误点名项目/团队层级）。用量=日账 SUM+60s 缓存单真源，判定滞后 ≤1 分钟，预算保存即时失效缓存。
- **公平使用（密钥级限额）**：`gw_api_key` 增每分钟 / 并发 / 每日 token 三限额列（null=不设限，行为与旧版逐字节一致）。数据面第二道闸以更严者拒：`429 rate_limit_exceeded` / `403 quota_exceeded`（message 点名密钥）。签发与门户表单按项目现值自动带出建议值。
- **汇总视图**：门户本月用量卡 + 逐密钥限额列；成员详情跨密钥用量汇总弹窗。
- **统计口径修复（批 0 遗留）**：渠道维度名称按维度分发（杜绝与渠道同 id 的应用名错换，重名回退 `name(code)`）；`model_not_found` 行别名折叠 `_unknown` 保留桶（随机别名不再增殖统计行，访问行保留原别名）。
- 错误码：数据面 `budget_exceeded`；管理面 `BIZ-7008`（预算参数非法）/ `BIZ-7009`（密钥限额非法）。

## [1.1.0] - 2026-12-22

### 新增（批 2 · 身份与权限）

- **组织模型**：团队 / 成员 / 一人多团队 / 项目（应用）归属团队。Flyway V3 建 `gw_team`、`gw_member`、`gw_team_member`、`gw_login_identity`、`gw_identity_source`、`gw_sync_run` 六表；存量 `gw_admin_user` 无损迁移为平台管理员成员后退役（管理员用户名密码不变，升级后直接可登录）；`gw_app` 增 `team_id` 并回填默认团队，应用语义升级为「项目」而 REST 契约不变。
- **角色权限（RBAC）**：四角色矩阵 `PLATFORM_ADMIN / MEMBER / READ_ONLY`（全局）× `TEAM_ADMIN`（团队内）。管理面 `@RequireRole` 注解 + 签名链后拦截器 + 团队范围校验；前端菜单按 `/auth/me` 画像渲染，越权返回 `BIZ-4003` 且不跳转登出。
- **初始化向导**：全新安装（成员表为空）自动进入 `/setup` 三步（建第一个超管 → 可选配身份源 → 完成），零配置交互部署；环境变量首管理员保留为无人值守静默路径（二者互斥于「零成员」前提，空密码不建号）。
- **身份源**：飞书 / 企业微信 / 钉钉三家直连开放平台 REST（fastjson2，零 SDK），凭据 AES-GCM 密文落库（复用主密钥）。控制台「身份源」页 + 登录页外部登录按钮。
- **通讯录同步**：手动 + 周期调度全量比对——部门→团队幂等 upsert、成员→登录身份→团队归属重建、离职→停用并级联停密钥 + 踢会话，本地创建不受影响；同步报告落库可审计。
- **账号合并**：外部登录按手机号 / 邮箱识别为同一成员——唯一命中自动绑定、零命中建档、冲突拒绝静默合并（`BIZ-7006`）交管理员裁决；管理员可绑定 / 解绑登录身份。
- **自助门户**：普通成员 / 团队管理员默认首页，密钥自助签发（明文一次性，归属本人）+ 模型目录 + 接入示例；范围限本人 ∪ 本团队项目，越权拒绝。
- **管理面接口**：新增团队 / 成员 / 初始化 / 身份源 / 门户 五组动作式 POST 端点（`/api/admin/v1/**`），数据面 `/v1/**` OpenAI 兼容零变化。

### 变更

- 首管理员引导改为**向导优先**：`docker-compose` / `.env` 的 `LLM_GW_ADMIN_USERNAME/PASSWORD` 由必填转为可选（留空走浏览器向导，设值静默建号）。
- 前端控制台新增 身份源 / 成员与团队 / 自助门户 / 初始化向导 / OAuth 回集 页面，原「应用与密钥」更名「项目与密钥」。

### 修复

- `DirectorySync` 计数器 `Integer` 拆箱 NPE、`last_sync_at` 建而未接线（致调度重复触发）、`providers` 映射启动期固化对测试替身不友好（改调用期现查）。
- `start.sh` 与 e2e 脚本中「全角括号紧跟变量名」在部分 locale 下被误并入标识符名报 unbound variable。

### 验证

- 后端 `mvn clean test` 395 全绿（ArchUnit 七条 + 集成含身份/同步/合并/门户/向导新 IT）；前端 127 全绿 + `tsc`/build 零错；e2e 十步真实上游全链（门户签发密钥 → 数据面回环）。

## [1.0.0] - 2026-12-20

### 新增（批 1 · 开源适配）

- 全新安装可用性：环境变量初始化首管理员（`LLM_GW_ADMIN_USERNAME/PASSWORD`，BCrypt，空表幂等）、Playground 虚拟应用基础种子、可选演示数据导入（`LLM_GW_DEMO_SEED` 或 `POST /api/admin/v1/demo/import`，demo- 前缀、mock 上游零外部请求）。
- 控制台随 jar 发布：`-Pconsole` 打包把 `web/dist` 注入 jar `static/`，SPA 路由回退与指纹资产缓存；`docker compose up -d` 一条命令拉起网关（含控制台）+ MySQL + Redis。
- 控制台运行时配置端点 `GET /api/console/v1/config`（签名密钥与日志平台地址下发）；接入代码示例对外地址可配置（`llm-gateway.data-plane.public-base-url`）。
- 访问行出口双版：默认全走标准输出（容器友好），`logging.config=classpath:logback-access-file.xml` 切换 JSONL 文件出口（路径可配，缺省与历史行为一致）。
- 解耦：Nacos/夜间平台重算/控制台平台外链改为「不配置即关闭」；`prod` 强制主密钥（缺失拒绝启动）；`DB_URL` 整串覆盖；启动/联调脚本通用化（`ENV_FILE/SPRING_PROFILES_ACTIVE/JAVA_OPTS/SERVER_PORT`；e2e 管理员密码改环境变量 `ADMIN_PASSWORD`）。
- 部署与协作：`Dockerfile`、`docker-compose.yml`、`.env.example`、中英 README、贡献/安全策略、部署指南。

### 修复

- 应用/密钥列表的路由名回显不再受 500 条隐性上限约束（按本页引用 id 批量解析）。
- 打包缺陷：bootstrap 模块重复 repackage 两次执行导致 fat jar 可能嵌入陈旧模块构件（本地仓库快照覆盖反应堆产物）——移除无 id 执行，仅保留父 POM 管理的 `repackage`。
