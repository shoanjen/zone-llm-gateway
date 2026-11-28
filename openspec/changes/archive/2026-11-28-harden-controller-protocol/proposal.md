# Proposal

## Why

逐行复审 13 个 Controller（管理面 669 行 + 数据面 226 行）后，owner 裁决四类规范缺口需一次性收敛：

1. **写端点返回 `ZoneResult<Void>`**：13 个管理面写端点（App×5、Channel×2、Notification×2、Provider×1、Route×1、Auth:logout×1）+ `StatsController.exportCsv` void 方法——前端联调拿不到任何结果状态，无法直接刷新界面。
2. **ChatCompletionController 编排残留**：summary 加工（脱敏/截断/开关判断）、流式订阅接线、300ms 轮询、dispose/closeOnce、错误事件体组装、释放编排——这些是应用层逻辑，此前被过宽地划入"OpenAI 协议豁免"。豁免的正当范围只有响应写出格式（`data: ` 行、`[DONE]`、错误体形状）。
3. **解析边界裸抛**：`CodeGenServiceImpl` `Long.parseLong(keyId)`、`StatsServiceImpl` ×4 `LocalDate.parse`——入参格式错误落 SYS-9999 兜底，应译 BIZ-4001；try-catch 缺失的规范场景未定义。
4. **Playground 非流式并发槽泄漏**（逐行审计顺带发现）：`ConcurrencyLimiter` 无 TTL 且契约「MUST finally release」，`PlaygroundAppServiceImpl.chatOnce` 成功路径不释放——泄漏满后 playground 应用永久 RATE_LIMITED。

owner 已裁决：数据面 chat 保持协议豁免（void 返回保留）；数据面 `/v1` 路径保留（OpenAI 生态约定，`base_url` 锚定版本段）；service 层所有 impl 公共方法最外层 try-catch 兜底。

## What Changes

- **写端点出参非空（管理面 14 处）**：状态变更返回后置状态 Res（`setKeyStatus/Owner/Route` → `ApiKeyRes`；`markRead` → `NotificationRes`）；资源删除/无资源返回语义 Ack Res（新增 `DeletedRes(id, resourceType)`、`MarkedRes(count)`、`LogoutRes(revokedAt)`）；`exportCsv` 改 `ResponseEntity<byte[]>`（保留下载语义，去 void）。
- **ChatCompletion 编排下沉**：新增 `DataPlaneChatAppService` + `DataPlaneStreamSink` SPI（与 PlaygroundStreamSink 同构）——认证/trace/summary 加工/治理/订阅接线/300ms 轮询/dispose/错误事件组装/并发释放全部归 service；web 只留头提取、响应头、PrintWriter 原语适配。**协议豁免边界收紧并声明**：豁免=写出格式（字节级 OpenAI 契约），不含编排逻辑。删除冗余 trace 绑定（authenticate 内已绑定）。
- **service impl 最外层兜底**：所有 `service.service.impl` 公共方法套 guard（`ZoneBusinessException`/`GatewayException` 原样透传；其余异常 `ZoneLog.error` 留痕后原样重抛，交全局 advice SYS-9999——禁吞异常破坏状态一致性）。
- **解析边界定码**：`keyId`/`from`/`to` 解析失败 → `BIZ-4001`（PARAM_INVALID），禁裸抛 `NumberFormatException`/`DateTimeParseException`。
- **Playground 泄漏修复**：`chatOnce` 成功路径 finally 释放并发额度。
- **规范沉淀（skill）**：SKILL.md Controller 三条第 2 款补「传输层适配白名单」、出参补「禁 Void」条、新增「边界解析定码」与「service impl 兜底 guard」条、路径版本化补「OpenAI 生态锚定豁免」（/v1）——文件在 `~/.zcode/skills/zone-coding-standards/`（仓库外资产，任务内登记）。

## Capabilities

### New Capabilities

（无——全部为既有能力的 requirement 修改/补充）

### Modified Capabilities

- `admin-api-contract`: 新增「写端点出参非空」requirement（三类返回形态 + 豁免边界）与「解析边界参数语义」requirement（格式错误 → BIZ-4001，禁 SYS-9999）。
- `data-plane`: 新增「路径前缀生态锚定」requirement（`/v1` 版本段由 OpenAI `base_url` 约定锚定）与「chat 编排归应用层」requirement（wire protocol 逐字节不变，编排位置变更）。
- `usage-governance`: 新增「Playground 非流式成功路径释放并发额度」scenario（并发槽 MUST finally release 契约的全链落实）。

## Impact

- **代码**：`web/controller/{App,Auth,Channel,Notification,Provider,Route,Stats}Controller`（出参）、`web/controller/dataplane/ChatCompletionController`（下沉瘦身 ~187→~60 行）、`web/advice`（不动）、`service/service`（新增 DataPlaneChatAppService + DataPlaneStreamSink SPI）、`service/service/impl/*`（guard + 解析定码）、`service/response`（新增 DeletedRes/MarkedRes/LogoutRes）、`PlaygroundAppServiceImpl`（泄漏修复）；前端零改动（mutation fire-and-forget，返回值渐进消费）。
- **协议**：管理面 13 个写端点 data 字段从 `null` → 有值（新增字段，前端不读则零影响）；数据面 wire protocol 逐字节不变。
- **规范资产**：`~/.zcode/skills/zone-coding-standards/{SKILL.md, references/layering-guide.md}`。
- **风险**：ChatCompletion 为数据面热路径（压测基线 9,200 流零丢帧/TTFT p99 27ms）——SPI 下沉后须回归 e2e + 压测对比。
