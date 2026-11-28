# Tasks

## 1. 部署前置与登记（容器 / 库 / 凭据 / 总纲）

- [x]1.1 建 MySQL 库 `nacos_config` + 新建 `infra/nacos-compose.yaml`（standalone、鉴权开、镜像 3.x daocloud 前缀；端口 8848/9848/9849 + 控制台端口显式非 8080；**部署前按总纲 4.2 双重检查**：逐端口 `lsof -nP -iTCP:<端口> -sTCP:LISTEN` + 第五节总表无预留）。验证：`docker compose -f infra/nacos-compose.yaml up -d` 后容器 Up，控制台可登录
- [x]1.2 核实并配置 MySQL 存储（3.x 配置键按官方 standalone-mysql 文档，2.x 键为 `spring.sql.init.platform=mysql` 备查）。验证：Nacos 配置发布后重启容器值仍在（落库证明，`SELECT COUNT(*) FROM nacos_config.config_info` > 0）
- [x]1.3 根 `.env` 新增 `NACOS_USERNAME`/`NACOS_PASSWORD` 槽位（不写进本项目任何文件）+ 总纲第六节脱敏登记。验证：`grep NACOS /Users/shoanjen/Projects/.env` 命中且总纲第六节出现脱敏条目
- [x]1.4 总纲登记四件套：第三节共享服务表新增 Nacos 行（归属 zone-llm-gateway）、第四节 4.1 保留端口表、第五节总表本项目行补端口、第十节变更记录；本项目 `AGENTS.md` 速览「中间件」行 + 备注。验证：各节 grep "Nacos"/"8848" 命中
- [x]1.5 修订 `openspec/config.yaml` context 约束行「不新增监听端口、不新增 Docker 容器/中间件」→ 按总纲登记流程引入语义（proposal 裁决项）。验证：修改后该行不再与 Nacos 登记事实矛盾

## 2. 依赖接入与 spike 实证

- [x]2.1 root pom `dependencyManagement` + infra pom 新增 `spring-alibaba-nacos-config:2023.0.3.3`（fastjson2 约定核查：确认依赖树无 jackson）。验证：`mvn -pl server/zone-llm-gateway-infrastructure dependency:tree | grep -E "nacos|jackson"` 显示 nacos-client 2.4.2 且无 jackson 数据绑定注入
- [x]2.2 application.yml 增 `spring.config.import: optional:nacos:zone-llm-gateway.json?group=ZONE_LLM_GATEWAY` + `spring.nacos.config.*`（凭据经环境变量占位）；dev/test/prod 三 profile 增兜底键 `llm-gateway.cors.allowed-origins`（现 4 个 localhost origin）+ prod 无凭据回退；common `GatewayProperties` 扩展 cors 兜底键；`scripts/start.sh` 增 Nacos 可用性提示（warn 不阻塞）。验证：`mvn -pl server/zone-llm-gateway-common test` 通过且 yml 三 profile diff 正确
- [x]2.3 Nacos 控制台发布初始配置 `zone-llm-gateway.json`（group `ZONE_LLM_GATEWAY`，内容 = 现硬编码白名单）。验证：控制台历史记录出现首版
- [x]2.4 spike 实证（design 风险表对应）：Boot 3.5 启动成功 + Listener initNotify 收到值 + 停容器后重启应用走 optional 兜底不阻塞。验证：启动日志三关键字（配置导入/initNotify 收值/兜底告警）；**若注解不可用或连通失败，按 design D1/D3 退路 ladder 执行并回写 design.md**

## 3. CORS 机制换装（核心代码）

- [x]3.1 domain 新建 `CorsPolicyProvider` 接口（返回当前白名单 `List<String>`）；infra 新建 `NacosCorsPolicyHolder`（`@NacosConfigListener(initNotify=true)` + `AtomicReference` 整表替换，初值取 `GatewayProperties` 兜底键；payload fastjson2/JsonUtil 解析）。验证：holder 单测（初值=兜底键、推送后替换、空 payload 拒绝保持旧值）通过
- [x]3.2 web 新建 `CorsFilter`（FilterRegistrationBean 注册 `/api/*`，per-request 读 domain 接口；methods/headers/maxAge 沿用既有值）+ 删除 `WebConfig.addCorsMappings`。验证：编译通过且 grep 无 addCorsMappings 残留
- [x]3.3 单测覆盖规格场景：白名单内放行/白名单外无 ACAO 头/热更后新 origin 生效/`/v1` 不经过 Filter 无 CORS 头。验证：`mvn -pl server/zone-llm-gateway-web test` 绿

## 4. 集成验证（收尾）

- [x]4.1 全量测试 + ArchUnit：`mvn test`（预期 167+ 新增全绿）+ ArchUnit 七条过（Nacos 依赖关在 infra 的守护实证）。验证：surefire 汇总与 ArchUnit 报告
- [x]4.2 e2e 七步回归（外部契约零变化）。验证：`bash scripts/e2e.sh` 七步全过
- [x]4.3 免重启热更实证（对应规格 Scenario）：控制台白名单加入新 origin（如 `http://localhost:5211`）→ 立即 curl 该 origin 预检得 ACAO 头；移除 → 无 ACAO 头；期间服务未重启。验证：curl 断言前后 diff
- [x]4.4 fail-safe 实证：停 Nacos 容器 → 重启应用（本地兜底生效）→ 控制台跨域仍可用 → 再起容器配置恢复推送。验证：两阶段 curl + 启动日志告警关键字

## Workflow follow-up

- 归档前将 `specs/config-center/spec.md` 增量合入主规格（archive 流程自动处理）
- 视需要将 Nacos 接入手册反哺 `zone-boot-template`（本次单项目范围，非强制项，留待 owner 另行裁决）
