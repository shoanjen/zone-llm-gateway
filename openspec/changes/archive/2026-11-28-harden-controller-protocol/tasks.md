# Tasks

## 1. 出参 Res 化（管理面 14 处）

- [x] 1.1 新建 `service.response`：`DeletedRes(Long id, String resourceType)`、`MarkedRes(long markedCount)`、`LogoutRes(String revokedAt)`
- [x] 1.2 AppController/AppAdminService：delete→`DeletedRes`；setKeyStatus/Owner/Route→`ApiKeyRes`（后置状态，service 返回刷新后实体转 Res）；deleteKey→`DeletedRes`
- [x] 1.3 ChannelController/ChannelAdminService：delete→`DeletedRes`；deleteModel→`DeletedRes`
- [x] 1.4 ProviderController/ProviderAdminService：delete→`DeletedRes`
- [x] 1.5 RouteController/RouteAdminService：delete→`DeletedRes`
- [x] 1.6 NotificationController/NotificationAdminService：markRead→`NotificationRes`（后置状态）；markAllRead→`MarkedRes`（repository.markAllRead 返回影响行数）
- [x] 1.7 AuthController/AdminAuthAppService：logout→`LogoutRes`（revokeAllSessions/logout 返回吊销时间戳）
- [x] 1.8 StatsController：exportCsv → `ResponseEntity<byte[]>`（BOM/表头/行由 StatsService.exportCostCsv 不变，response 头移入 ResponseEntity）
- [x] 1.9 前端渐进消费核查：grep 前端对 13 个端点 resp.data 的既有读取（fire-and-forget 预期零改动），登记结论——**核查发现回归**：Stats.tsx window.open 无法携带 Zone-Access-Token 签名头 → CSV 下载 401；已修（client.ts 新增签名下载 downloadFile(blob+content-disposition)，Stats.tsx 切换）

## 2. ChatCompletion 编排下沉

- [x] 2.1 新建 `service.service.DataPlaneStreamSink` SPI：`boolean onFrame(String payload)`（false=断连）、`void onError(String errorJson)`；新建 `DataPlaneChatAppService` 接口：`NonStreamChatResult chatOnce(cmd, body)`、`void chatStreaming(cmd, body, sink)`
- [x] 2.2 实现：认证/ZoneTraceContext/summary 加工（buildSummary+props 随迁）/checkGovernance/runNonStream/runStream 归 service；非流式 finally 释放、流式 closeOnce/300ms 轮询/dispose/upstreamErr/错误事件 JSON 组装（OpenAI 形状）归 service
- [x] 2.3 ChatCompletionController 瘦身：头提取/响应头/PrintWriter sink 适配器（data: 行写+checkError 回传）；删冗余 trace 绑定；类注释声明豁免边界（写出格式豁免、编排已下沉）；目标 ~60 行
- [x] 2.4 PlaygroundAppServiceImpl.chatOnce 改 try/finally 释放（泄漏修复）
- [x] 2.5 wire 协议快照对照：非流式响应体/头逐字节 diff、流式帧序列（正常/上游报错/客户端断连三场景）与改造前一致

## 3. 解析定码 + impl guard

- [x] 3.1 CodeGenServiceImpl：keyId parseLong → BIZ-4001「keyId 须为数字」
- [x] 3.2 StatsServiceImpl：from/to LocalDate.parse 收敛私有 parseDate → BIZ-4001「{field} 须为 yyyy-MM-dd」
- [x] 3.3 AdminAuthAppServiceImpl.currentSession parseLong 补防御性 try-catch（与审计切面同款）
- [x] 3.4 service.service.impl 全部 12 类公共方法套 guard（D3 模板：定码异常透传 / 其余留痕重抛）；管道 impl 透传 GatewayException 保证 SSE 错误渲染不变
- [x] 3.5 单测：keyId=abc → BIZ-4001、from=2026/11/01 → BIZ-4001、guard 对未预期异常留痕重抛（advice SYS-9999 语义不变）

## 4. 验收回归

- [x] 4.1 mvn test 全绿（基线 167 + 新增用例）
- [x] 4.2 e2e 七步（签名调用）全过；管理面 13 个写端点响应 data 非空抽查（curl 断言 code=200 且 data != null）
- [x] 4.3 wire 协议对照：数据面非流式响应逐字节 diff + 流式三场景帧序列对照（改造前后快照）
- [x] 4.4 Playground 连发 > 并发上限次数非流式成功调用，无 concurrency limit exceeded（泄漏修复实证）
- [x] 4.5 UI 冒烟：登录/应用页/审计页/Playground 流式（前端零改动实证）
- [ ] 4.6 压测对比（可选强基线，**延后登记**）：k6 load-node.mjs 为旧 GET/PUT 协议且无签名（过期标注已加），重跑前须按 e2e.sh signed_admin 重写管理面段；本轮以 e2e 七步 + wire 三场景快照 + 15 连发泄漏实证替代行为回归

## 5. 规范沉淀（skill，仓库外资产 ~/.zcode/skills/zone-coding-standards/）

- [x] 5.1 SKILL.md Controller 三条第 2 款补「传输层适配白名单」（Draft A：头/路径/IP→契约字段映射合规，业务加工禁止，判定问句=换传输层还存在吗）
- [x] 5.2 SKILL.md Controller 三条第 2 款出参补「禁 Void」条（Draft B：三分法后置 Res/Ack Res/byte[] 下载；豁免须 spec 声明）
- [x] 5.3 SKILL.md 新增「边界解析定码」+「service impl 兜底 guard（留痕重抛）」条（Draft C + D3；try-catch 三场景白名单：边界翻译/资源清理 finally/切面异步兜底）
- [x] 5.4 SKILL.md 路径版本化补「OpenAI 生态锚定豁免」条（/v1；管理面不适用）
- [x] 5.5 layering-guide.md 出参示例同步（Void 反例 → DeletedRes/后置 Res 正例）

## 6. 收尾

- [x] 6.1 AGENTS.md 批次登记 + 总纲变更记录
- [x] 6.2 `openspec validate` + 归档前核查（spec delta 场景全绿）
