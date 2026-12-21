# Zone LLM Gateway

企业级团队 LLM 网关（open source）：**OpenAI 兼容数据面 + 管理控制台一体化**。自带路由/容灾、限流配额、用量计量与成本统计，单镜像开箱即用。

- **OpenAI 100% 兼容数据面**：`/v1/chat/completions`（非流式 + SSE 流式）、`/v1/models`；现有 SDK/工具把 `base_url` 指向网关即可接入，鉴权用 `sk-llm-*` 密钥（Bearer）。
- **控制台**：应用与密钥管理、厂商/渠道/模型/路由管理（路由为可视化流水线画布）、实时监控、用量统计、Playground 调试台；随网关 jar 同端口发布，打开根路径即用。
- **路由与容灾**：别名 → 多渠道候选（优先级/权重/降级），首帧门流式容灾切换、429/402 拉黑与渠道健康滑动窗口。
- **治理**：应用级 QPM 限流、并发上限、日/月 token 配额；密钥级路由绑定与应用默认路由。
- **计量与可观测**：每次调用一条 JSON 访问行（token 用量/成本/每跳容灾尝试/耗时/trace 关联），标准输出或 JSONL 文件出口，可对接任意采集器（ELK/Loki/ClickHouse…）。
- **凭据安全**：上游厂商 API Key 不入库不入日志（环境变量引用或 AES-GCM 加密存储），数据面密钥仅存盐化哈希。

技术栈：Java 21 · Spring Boot 3.5 · MyBatis-Plus · React 18 + Vite + antd 5。许可证：[Apache-2.0](LICENSE)。

## 快速开始（Docker，推荐）

前置：Docker（含 compose 插件）。

```bash
git clone https://github.com/shoanjen/zone-llm-gateway.git
cd zone-llm-gateway
cp .env.example .env
# 编辑 .env：必填 MYSQL_ROOT_PASSWORD / LLM_GW_MASTER_KEY / ZONE_SIGN_SECRET（管理员账号走初始化向导，可选）
docker compose up -d
```

打开 `http://localhost:8215`：全新安装会自动进入**初始化向导**——浏览器里创建第一个超级管理员（再可选配置飞书/企微/钉钉身份源），全程无需编辑配置文件。无人值守部署也可在 `.env` 预置 `LLM_GW_ADMIN_USERNAME/PASSWORD` 静默建号后直接登录。

首次体验：把 `.env` 里 `LLM_GW_DEMO_SEED=true`（或登录后调 `POST /api/admin/v1/demo/import`）导入演示数据，到 Playground 选 `demo-chat` 即可对话——演示渠道走内置 mock 上游，**不需要任何厂商 API Key**。真实接入：控制台建厂商/渠道/模型 → 配路由别名 → 给应用签发 `sk-llm-*` 密钥。

```bash
curl http://localhost:8215/v1/chat/completions \
  -H "Authorization: Bearer sk-llm-…" -H "Content-Type: application/json" \
  -d '{"model":"glm-4-flash","messages":[{"role":"user","content":"你好"}]}'
```

## 快速开始（jar）

前置：JDK 21、MySQL 8、Redis 7、Maven 3.9。

```bash
cd web && pnpm install && pnpm build && cd ..   # 控制台打进 jar（可选，跳过则只起 API）
cd server && mvn -pl zone-llm-gateway-bootstrap -am package -Pconsole -DskipTests
DB_URL='jdbc:mysql://…' DB_USER=… DB_PASSWORD=… REDIS_HOST=… \
LLM_GW_MASTER_KEY=… LLM_GW_ADMIN_PASSWORD=… ZONE_SIGN_SECRET=… SPRING_PROFILES_ACTIVE=prod \
java -jar server/zone-llm-gateway-bootstrap/target/zone-llm-gateway-bootstrap-1.0.0.jar
```

不带控制台：去掉 `-Pconsole` 与前端构建即可。开发模式（本机 MySQL/Redis、热重载文档）见 [CONTRIBUTING.md](CONTRIBUTING.md) 与 `scripts/start.sh`。

> 二方包说明：网关依赖 `com.zone.middleware` 套件，构件发布在其 [GitHub Pages Maven 仓库](https://shoanjen.github.io/zone-middleware-support/maven-repo)（`server/pom.xml` 已声明）。使用 `mirrorOf=*` 全量镜像或无法访问 GitHub Pages 的环境，构建前置步骤见 [CONTRIBUTING.md](CONTRIBUTING.md)。

## 配置项速览

| 环境变量 | 作用 | 缺省 |
|---|---|---|
| `DB_URL` | 数据库连接串（整串覆盖，容器内网免 TLS） | 由 `DB_HOST/DB_PORT/DB_NAME` 拼接 |
| `REDIS_HOST/PORT/PASSWORD/DB` | Redis 连接 | localhost:6379，db4 |
| `LLM_GW_MASTER_KEY` | 主密钥（加密渠道凭据；**首次设置后不可更换**） | dev 回退开发值，prod 缺失拒绝启动 |
| `LLM_GW_ADMIN_USERNAME/PASSWORD` | 首管理员静默初始化（可选；留空则首次进入初始化向导建号，管理员表为空时生效） | 空（走向导） |
| `LLM_GW_DEMO_SEED` | 启动导入演示数据（幂等） | false |
| `ZONE_SIGN_SECRET` | 管理面接口签名密钥 | prod 缺失签名链拒绝 |
| `LLM_GW_PLATFORM_ENABLED`* | 夜间聚合纠偏（接日志平台时） | false |

行为键（`llm-gateway.*`，yml 可调）：数据面摘要开关与上限、容灾参数（超时/拉黑/候选数）、限流缺省、失败访问行限速、平台查询端点、控制台外链地址、接入示例对外地址等，逐键说明见 `server/zone-llm-gateway-bootstrap/src/main/resources/application*.yml` 注释。

*平台相关键以 `application.yml` 为准（`llm-gateway.platform.*`）。

## API 概览

| 面 | 前缀 | 说明 |
|---|---|---|
| 数据面 | `/v1/**` | OpenAI 兼容：chat completions（含 SSE）、models；`Authorization: Bearer sk-llm-*` |
| 管理面 | `/api/admin/v1/**` | 动作式 POST + 接口签名（`Zone-Access-Token`）+ 会话令牌（`Zone-Auth-Token`）；dev 环境有 Knife4j 文档 `/doc.html` |
| 控制台配置 | `/api/console/v1/config` | 只读：签名密钥与日志平台地址运行时下发 |

访问行（每次调用的 JSON 结构化日志）字段：`time/appName/path/method/code/traceId/reqId/msg/class/attrs`（attrs 内含 appId、alias、channelId、tokens、cost、attempts 每跳容灾、latency 等），对接方式见 [docs/部署指南.md](docs/部署指南.md)。

## 已知边界

- 管理面签名密钥随控制台公开（防第三方篡改/防重放，非防页面阅读）；多人角色/权限体系规划中。
- 目前为单管理员账号；成员/团队体系（多用户、SSO）在路线图中。
- 日志检索不在本控制台内：网关负责发全发准，检索建议对接你自己的日志系统。
- 上游适配器内置 OpenAI 兼容、mock 与智谱/DeepSeek/硅基流动等常见厂商（OpenAI 兼容协议通用覆盖）。

## 开发

见 [CONTRIBUTING.md](CONTRIBUTING.md)（构建/测试/联调未发布的二方包/镜像排除），详细设计文档在 `docs/`。安全漏洞报告见 [SECURITY.md](SECURITY.md)。

## License

[Apache-2.0](LICENSE) © 2026 shoanjen
