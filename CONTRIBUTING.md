# 贡献指南

感谢关注 zone-llm-gateway。本文件帮你把环境跑起来并了解协作约定。

## 开发环境

- JDK 21、Maven 3.9、Node 20+/pnpm 9、MySQL 8、Redis 7
- 后端为 DDD 六模块（`server/zone-llm-gateway-{common,domain,infrastructure,service,web,bootstrap}`，依赖方向 `web → service → domain ← infrastructure`，bootstrap 为装配根），前端在 `web/`（React 18 + Vite + antd 5）

### 构建与测试

```bash
# 后端全量（需本机 MySQL/Redis；集成测试使用独立库 zone_llm_gateway_test，跑完自动删）
cd server && mvn clean test

# 并行/多检出场景：用隔离参数错开测试库与 Redis db
cd server && mvn clean test -Dgw.it.db-name=zone_llm_gateway_test_<name> -Dgw.it.redis-db=<1-15>

# 前端
cd web && pnpm install && pnpm test && pnpm build
```

依赖说明：网关依赖 [`zone-middleware-support`](https://github.com/shoanjen/zone-middleware-support)（统一返回体/异常/日志/Redis/HTTP/签名鉴权二方包），正式版发布在其 [GitHub Pages Maven 仓库](https://shoanjen.github.io/zone-middleware-support/maven-repo)，`server/pom.xml` 已声明，正常构建无需额外配置。

### ⚠️ 使用全量镜像（`mirrorOf=*`）的构建环境必读

`com.zone.middleware` 构件不在公共中央仓库。若你的 `settings.xml` 配置了 `mirrorOf=*` 的镜像（阿里云/华为云等），镜像会把上述仓库也劫持走、导致构件解析失败。请给镜像加排除：

```xml
<mirrorOf>*,!zone-middleware-releases</mirrorOf>
```

若你的网络环境无法访问 GitHub Pages，可把该仓库的构件同步到内部 Maven 仓库（如 Nexus/Artifactory）并覆盖解析地址——在 `settings.xml` 的 profile 里加同名仓库 `zone-middleware-releases` 指向内部地址即可（id 相同时 settings 优先）；或按下一节把套件源码本地 install 后用 SNAPSHOT 覆盖构建。

### 本地联调未发布的二方包改动

suite 有未发布改动时，先把套件 install 到本地仓库，再以版本覆盖构建网关：

```bash
cd zone-middleware-support && mvn -Drevision=1.0.x-SNAPSHOT clean install
cd zone-llm-gateway/server && mvn -Dzone-middleware.version=1.0.x-SNAPSHOT clean test
```

### 开发模式

```bash
bash scripts/start.sh          # 打包并启动网关（dev profile；凭据文件按 ENV_FILE→项目根 .env→上级 .env 解析）
cd web && pnpm dev             # 控制台 dev server（5209），/api 代理到 8215
```

dev 环境带接口文档：`http://localhost:8215/doc.html`（basic 认证）。

## 分支与提交

- 主分支 `master`；功能开发从其切出特性分支（如 `feat/xxx`、`batch-xxx`），就绪后发 PR。
- 提交信息中文为主，格式 `type(scope): 摘要`（type = feat/fix/refactor/test/docs/chore/…）。
- 请在提交前保证：后端 `mvn clean test` 与前端 `pnpm test && pnpm build` 全绿；新行为先写失败测试再实现（TDD）。

## 编码规范要点

- 方法入参 ≥2 个必须抽成单一对象（Controller 层 `XxxReq`、其他层语义对象）；出参用 `XxxRes`，实体/DO 不进接口签名。
- JSON 统一 fastjson2（禁 jackson）；日志走 ZoneLog 门面；事务用编程式 `TransactionTemplate`（禁 `@Transactional`）。
- 异常体系：管理面 `ZoneBusinessException` + BIZ 错误码；数据面 `GatewayException` + OpenAI 错误体。
- 分层由 ArchUnit 七条规则守护（`bootstrap` 模块测试），违规构建即红。
- 接口路径必须版本化（`/api/admin/v1/**`、`/v1/**`）。

## 目录速览

```
server/   后端六模块（bootstrap 为装配根与启动入口）
web/      控制台（React 18 + Vite）
docs/     设计文档与需求基线
specs/    交付规格（spec-kit）
scripts/  start.sh / e2e.sh
```
