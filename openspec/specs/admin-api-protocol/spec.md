# admin-api-protocol Specification

## Purpose

定义管理面 `/api/admin/v1/**` 的协议契约：动作式 POST 约定、请求契约对象（继承二方包 BaseRequest）、分页契约与 GET 白名单。端点行为语义（做什么）仍由 admin-api 各 Requirement 承载，本能力只约束「请求怎么发」。

## Requirements

### Requirement: 动作式 POST 协议

管理面查询与写入端点 SHALL 采用 POST 动作式约定：列表/分页查询为 `POST /<资源>/page`，创建为 `POST /<资源>/create`，更新为 `POST /<资源>/update`，删除为 `POST /<资源>/delete`，子资源分页查询为 `POST /<资源>/<子资源>/page`，资源级动作为 `POST /<资源>/<动作>`（如 `/keys/status`、`/apps/default-route`）。SHALL 保留的 GET 白名单：路径参数详情端点（`/logs/{traceId}`、`/channels/{id}/models`、`/apps/{id}/code-samples`）、`/auth/me`、CSV 导出端点（浏览器下载语义）。除白名单外，管理面 SHALL NOT 存在携带查询参数的 GET 端点，SHALL NOT 存在 PUT/DELETE 动词端点。

#### Scenario: 分页查询走动作式 POST

- **WHEN** 控制台请求应用列表（page=1&size=20&keyword=x 的等价查询）
- **THEN** 请求为 `POST /api/admin/v1/apps/page`，查询条件在请求体 `AppPageReq` 中，响应数据与既有行为一致

#### Scenario: 更新与删除走动作词

- **WHEN** 控制台更新路由基础信息或删除应用
- **THEN** 请求分别为 `POST /routes/update` 与 `POST /apps/delete`（请求体携带 id），不再使用 PUT/DELETE 动词

#### Scenario: GET 白名单保留

- **WHEN** 控制台打开日志详情（/logs/{traceId}）或导出成本 CSV
- **THEN** 仍以 GET 访问，行为与既有一致

#### Scenario: 非白名单动词清零

- **WHEN** 对管理面控制器代码做动词自查（grep @GetMapping/@PutMapping/@DeleteMapping）
- **THEN** 命中仅为白名单端点，其余查询与写入均为 @PostMapping

### Requirement: 请求契约对象

管理面全部请求体 SHALL 封装为 Req 对象并继承二方包 `BaseRequest`（reqId/platform/timestamp 等终端契约字段自动具备）；参数校验注解（jakarta.validation）SHALL 标注在 Req 字段上，校验失败由全局异常处理器转换为 `BIZ-4001` 字段级提示。Controller SHALL NOT 接收领域实体、`Map<String,Object>` 或 `JSONObject` 作为请求体；Req → 领域对象的转换 SHALL 归应用服务/装配器，Controller SHALL NOT 做 DTO 转换。

#### Scenario: 校验注解生效

- **WHEN** 创建应用请求缺少必填的 appCode（@NotBlank 标注于 AppUpsertReq）
- **THEN** 返回 `BIZ-4001` 且 message 含字段级提示，不进入应用服务

#### Scenario: 无契约入参清零

- **WHEN** 对管理面控制器做入参自查（grep @RequestBody 的泛型与类型）
- **THEN** 全部为 `*Req` 类型，无实体/Map/JSONObject

#### Scenario: BaseRequest 契约字段自动具备

- **WHEN** 客户端在任意 Req 请求体中携带 reqId 与 timestamp
- **THEN** 服务端经 BaseRequest 字段接收（日志可关联），无需各资源 Req 重复定义

### Requirement: 分页请求契约

分页查询 SHALL 使用 `PageReq extends BaseRequest`（page/size）加资源特定过滤字段（如 keyword/status/时间区间）；page 缺省 1、size 缺省 20，size 钳制语义与既有实现一致（日志类 ≤200、其余 ≤500 上限）。分页响应结构保持 `{total, records}`。

#### Scenario: 缺省分页与钳制

- **WHEN** 请求体 page/size 均缺省或 size 超上限
- **THEN** 按缺省值执行、size 钳制到上限，响应结构与既有一致

### Requirement: 契约兼容边界

协议切换 SHALL NOT 改变：统一返回体外壳与 BIZ 错误码体系（admin-api-contract 承诺）、管理面认证机制（admin-api 管理面认证）、数据面 `/v1/**` OpenAI 兼容协议与契约面隔离、路径前缀版本化基座 `/api/admin/v1`（2026-11-28 Controller 路径规范第 3 条落版本段；端口不变）。

#### Scenario: 数据面回归不受影响

- **WHEN** 协议切换完成后执行数据面集成测试（9 场景）与 OpenAI 兼容冒烟
- **THEN** 全部通过，数据面请求/响应形态零变化

#### Scenario: 外壳与错误码不变

- **WHEN** 管理面任一迁移后端点成功或失败
- **THEN** ZoneResult 外壳（success/code/message/data）与 BIZ/SYS 码体系与切换前一致

### Requirement: 前端调用同步

React 控制台全部页面调用点 SHALL 与新协议同步：`client.ts` 请求封装保持 `api(method, path, data)` 签名不变，页面查询/写入全部切换为 POST + Req 请求体，TypeScript Req 类型与后端字段一一对应；全站 SHALL NOT 存在调用已迁移端点的旧 GET/PUT/DELETE 残留。

#### Scenario: 全站功能不回归

- **WHEN** 对控制台 10 页执行浏览器走查（列表/筛选/新建/编辑/删除/导出）
- **THEN** 全部功能与切换前行为一致，网络面板无旧动词请求
