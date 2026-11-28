# Spec Delta

## Purpose

为本项目提供无需重启即可更新的动态业务配置能力（Nacos 配置中心，单项目归属），首个配置项为管理面 CORS 白名单；配置中心不可用时以本地默认值 fail-safe 运行，凭据只经工作区根 `.env` 提供。

## ADDED Requirements

### Requirement: 管理面 CORS 白名单运行期动态更新

管理面 `/api/**` 的跨域白名单 SHALL 支持运行期动态更新：运维在配置中心更新允许的 origin 列表后，服务端 MUST 在不重启的情况下对后续请求按新白名单生效。白名单机制 MUST 仅作用于管理面路径；放行语义沿用既有决策（methods：GET/POST/PUT/DELETE/OPTIONS；headers 不限；预检缓存 1 小时）。

#### Scenario: 新域名接入免重启生效

- **WHEN** 运维在配置中心将新域名加入 CORS 白名单并发布
- **THEN** 该新 origin 发起的跨域预检与实际请求在无需服务重启的情况下获得放行响应头

#### Scenario: 白名单外来源不放行

- **WHEN** 请求的 Origin 不在当前生效白名单内
- **THEN** 响应不携带 `Access-Control-Allow-Origin` 头，浏览器侧跨域被拦截

### Requirement: 数据面保持无 CORS

数据面 `/v1/**` SHALL 不开启跨域：任何路径下均 MUST 不返回 CORS 放行响应头（沿用 docs/02 基线「SDK 服务端调用无浏览器场景」决策），白名单动态化 MUST NOT 扩散到数据面。

#### Scenario: 数据面跨域预检不放行

- **WHEN** 对 `/v1/**` 发起携带 Origin 的跨域预检或实际请求
- **THEN** 响应不携带 `Access-Control-Allow-Origin` 头

### Requirement: 配置中心不可用时 fail-safe 启动与运行

配置中心不可用 MUST NOT 阻塞应用启动：启动时无法连接配置中心，应用 SHALL 以本地兜底默认值（各 profile yml）继续运行并记录告警日志；运行期配置中心连接中断，服务 SHALL 以最近一次成功获取的白名单继续服务，MUST NOT 回退为空列表或放行所有来源。

#### Scenario: 启动时配置中心宕机

- **WHEN** 应用启动时 Nacos 不可达
- **THEN** 应用正常完成启动，CORS 白名单取本地兜底默认值，日志输出配置中心不可用告警

#### Scenario: 运行期连接中断保持最近值

- **WHEN** 应用运行中与配置中心的连接中断且未收到新配置
- **THEN** CORS 判定继续使用中断前最近一次生效的白名单

### Requirement: 配置中心凭据边界

配置中心凭据 MUST 只经工作区根 `.env` 槽位（`NACOS_USERNAME` / `NACOS_PASSWORD`）注入，项目文件中 MUST NOT 出现明文生产凭据；dev/test profile 可携带回退值，prod profile MUST 无回退（缺失即配置中心连接失败并走 fail-safe），凭据登记须在总纲第六节脱敏登记。

#### Scenario: 项目文件无明文生产凭据

- **WHEN** 检查本项目各 yml 与代码
- **THEN** prod 无任何 Nacos 凭据回退值；dev/test 仅有显式标注的回退值；生产凭据仅存在于根 `.env` 引用

### Requirement: 白名单变更可追溯

配置中心上的白名单变更 SHALL 具备历史可查能力（版本记录含变更内容与时间），用于事后追溯某次域名接入或回收的操作。

#### Scenario: 追溯白名单变更历史

- **WHEN** 运维查询配置中心该配置项的历史版本
- **THEN** 可看到历次变更的内容与时间记录
