# Proposal

## Why

管理面 CORS 白名单目前硬编码在 `WebConfig.addCorsMappings`（4 个 localhost origin，连 yml 键都没有），新域名接入需要改代码、重新构建、重启才能生效——与管理面渠道/路由已高度动态化的形态脱节。引入本项目专属配置中心（Nacos）后，CORS 白名单等业务公共参数改为「控制台改配置 → 实时推送 → 无需重启生效」。本次定位为**单项目配置中心**（非 workspace 共享基建），容器归属本项目登记。

## What Changes

- 新增 Nacos Server 3.x Docker 单机容器（归属 zone-llm-gateway；端口 8848/9848/9849 双重检查后登记；存储复用 MySQL 3306 共享实例，独立库 `nacos_config`）
- 新增依赖 `com.alibaba.cloud:spring-alibaba-nacos-config:2023.0.3.3`（官方 Boot 3 独立组件，零 Spring Cloud 依赖；传递 nacos-client 2.4.2）
- **BREAKING（组件级，外部契约不变）**：管理面 CORS 机制换装——`WebConfig.addCorsMappings` 硬编码退役，改为 `CorsFilter` per-request 读取动态白名单（仍只对 `/api/**` 开放，数据面 `/v1` 保持不开，与 docs/02 基线一致）
- 配置接入：`spring.config.import: optional:nacos:...` + infra 层 Nacos 适配 holder（`@NacosConfigListener`），本地 yml 保留兜底默认值，Nacos 不可用不阻塞启动
- 根 `.env` 新增 `NACOS_USERNAME` / `NACOS_PASSWORD` 槽位（Nacos 3.x 默认开客户端鉴权）
- **约束修订（owner 裁决项）**：`openspec/config.yaml` context 中「不新增监听端口、不新增 Docker 容器/中间件」为本变更成立前提需修订——该行系 2026-11-13 初始化快照，与统领性总纲根 AGENTS.md 的「新中间件按登记流程引入」路径冲突；owner 已明确拍板引入 Nacos，本变更落地时同步修订该行为「容器/端口经总纲登记流程引入」语义，并留 Nacos 登记
- 登记义务（总纲第 6 条强制）：第三节共享服务表新增 Nacos 行、第四节 4.1 保留端口表、第五节总表本项目行、第六节凭据槽位（脱敏）、第十节变更记录；本项目 AGENTS.md 速览「中间件」行 + 备注

## Capabilities

### New Capabilities

- `config-center`: 动态业务配置能力——Nacos 拉取与推送热更、启动失败兜底（本地默认值 fail-safe）、凭据经根 `.env`、管理面 CORS 白名单作为首个动态化配置项（含数据面 `/v1` 无 CORS 的保留性约束）

### Modified Capabilities

<!-- 无：现有 specs 中无 CORS/配置中心相关条目（已 grep 核实零命中）；data-plane「无 CORS」决策在本能力场景中保留性覆盖，规格本身不变 -->

## Impact

- **代码**：server 六模块——common（`GatewayProperties` 增 `llm-gateway.cors.allowed-origins` 兜底键）、infrastructure（Nacos holder + 新依赖落位）、web（`CorsFilter` 换装、`WebConfig.addCorsMappings` 删除）、bootstrap（application.yml `spring.config.import` + 三 profile 兜底键、`infra/nacos-compose.yaml` 新建、`scripts/start.sh` Nacos 可用性提示）
- **部署**：新容器 `llmgw-nacos`；MySQL 新建库 `nacos_config`（root/rootroot 共享实例，禁另起实例）
- **依赖**：root pom dependencyManagement + infra pom 新增 starter；无 jackson 引入（组件依赖树已核实干净）
- **前端**：零变化（CORS 白名单机制纯服务端）
- **测试**：单测新增 CorsFilter 白名单/动态刷新用例 + holder 兜底语义用例；ArchUnit 七条不受影响（Nacos 依赖关在 infra）；e2e 七步不涉 CORS 零变化
- **文档**：工作区根 `AGENTS.md` 五处登记 + 本项目 `AGENTS.md` 速览 + `openspec/config.yaml` 约束行修订
