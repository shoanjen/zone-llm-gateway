# 更新日志

本文件格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本遵循语义化。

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
