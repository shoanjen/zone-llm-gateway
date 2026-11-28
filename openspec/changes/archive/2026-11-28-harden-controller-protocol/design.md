# Design

## Context

13 个 Controller 逐行复审后的三类残留：管理面写端点 `ZoneResult<Void>` ×12 + exportCsv void；ChatCompletionController 保留认证后编排（summary 加工/订阅接线/轮询/dispose/错误组装/释放）——此前被过宽划入协议豁免；解析边界（keyId parseLong、from/to LocalDate.parse ×4）裸抛落 SYS-9999。另发现 Playground `chatOnce` 成功路径并发槽泄漏（ConcurrencyLimiter 无 TTL，契约 MUST finally release）。

owner 裁决：数据面 chat 保持协议豁免（void 返回）；`/v1` 保留（生态锚定）；service impl 公共方法最外层 try-catch 兜底。

## Goals / Non-Goals

**Goals:**
- 管理面出参 100% 携带业务语义（13 端点 + exportCsv）
- ChatCompletion 编排归应用层（wire protocol 逐字节不变），controller ~187→~60 行
- 解析失败 → BIZ-4001；service impl 全量 guard（留痕不吞）
- Playground 并发泄漏修复
- 三条新规沉淀进 zone-coding-standards skill

**Non-Goals:**
- 数据面 wire protocol 任何变化（逐字节兼容是硬约束）
- 前端改动（mutation fire-and-forget，返回值渐进消费）
- 管理面路径前缀变化（上一批已定 /api/admin/v1）
- infra 层仓储 impl 的 guard（owner 范围限定 service 层）

## Decisions

### D1 · Void 出参三分法（而非统一 AckRes）

状态变更 → 后置状态 Res（ApiKeyRes/NotificationRes，前端可直接替换行）；删除/无资源 → 语义 Ack Res（DeletedRes/MarkedRes/LogoutRes）；下载 → `ResponseEntity<byte[]>`。备选「统一 ActionRes(action,id)」被否：字段语义弱、前端仍需拼装；备选「全部返回资源 Res」对删除端点无意义（资源已不存在）。新 Res 落 `service.response`：`DeletedRes(Long id, String resourceType)`、`MarkedRes(long markedCount)`、`LogoutRes(String revokedAt)`。

### D2 · ChatCompletion 下沉 = Playground SPI 模式镜像，豁免边界收紧

新增 `service.service.DataPlaneChatAppService`（接口）+ `service.service.DataPlaneStreamSink`（SPI，与 PlaygroundStreamSink 同构）：

```
service 侧（DataPlaneChatAppServiceImpl）
├── chatOnce(cmd, body) → 认证/trace/summary/治理/runNonStream/finally 释放
│     返回 NonStreamChatResult(body, channelCode, retried, traceId)
└── chatStreaming(cmd, body, sink)
      认证/trace/summary/治理 → runStream 订阅接线、300ms 轮询、checkError→dispose、
      upstreamErr 汇集、错误事件组装（OpenAI 形状 JSON）、[DONE]、释放
      → sink 回调：onFrame(payload) 返回 boolean（false=客户端断连）、onError(errorJson)

web 侧（ChatCompletionController 瘦身）
├── 头提取（Authorization/IP → cmd）、响应头（X-Gw-Trace-Id/X-Gw-Channel/X-Gw-Retried/Content-Type）
├── PrintWriter sink 适配器：onFrame→"data: {payload}\n\n"+flush+checkError 判定（OpenAI 字节契约在此）
└── 方法签名保持 void（owner 裁决：协议豁免，注释声明）
```

备选「controller 直接调 pipeline 保持现状 + 只挪 summary」被否：轮询/dispose/错误组装才是编排主体，半挪治标。buildSummary 归 chatOnce/chatStreaming（开关 props 与 SensitiveMasker 依赖随迁 service）。删除 controller L61 冗余 trace 绑定（authenticate 内已绑定同一值）。

### D3 · service impl 兜底 guard = 「留痕重抛」，非吞异常

每个 `service.service.impl.*` 公共方法套类内私有 guard：

```java
private <T> T guard(String method, Supplier<T> action) {
    try {
        return action.get();
    } catch (ZoneBusinessException | GatewayException e) {
        throw e;                                  // 定码异常原样透传（原码语义归 advice）
    } catch (RuntimeException e) {
        ZoneLog.error(className, method, "未预期异常: {}", e, e.getMessage());
        throw e;                                  // 留痕后重抛，advice SYS-9999 兜底
    }
}
```

- **留痕重抛而非吞/转码**：吞异常破坏部分更新状态一致性；转 BIZ-5001/SYS-9999 会与 advice 重复翻译且污染码段（SYS- 段二方包独占）。guard 的增量价值 = service 边界带方法上下文的错误留痕 + 强制防御姿态。
- 受影响 impl：service.service.impl 全部 12 类公共方法（管理面 CRUD/查询/认证/Playground/管道/统计/代码生成）。管道 impl（DataPlanePipelineServiceImpl）guard 透传 GatewayException 保证 controller 现有 SSE 错误渲染不变。
- 替代方案「AOP 切面统一兜底」被否：owner 明确要求 impl 最外层 try-catch（显式 > 隐式，排查时栈顶可见）。

### D4 · 解析定码落点 = service 边界单点

`CodeGenServiceImpl`（keyId parseLong → try-catch → BIZ-4001「keyId 须为数字」）、`StatsServiceImpl`（from/to LocalDate.parse 收敛到私有 `parseDate(String, String field)` → BIZ-4001「{field} 须为 yyyy-MM-dd」）。AdminAuthAppServiceImpl.currentSession 的 parseLong 补防御性 try-catch（与 AdminAuditAspect 同款）。

### D5 · Playground 泄漏修复 = finally 语义对齐数据面

`chatOnce` 改 try/finally（finally 释放），与 ChatCompletionController.nonStreamChat 语义一致；chatStreaming 已有一次性 release（保持）。

### D6 · /v1 豁免条款进 skill

路径版本化条目补「协议生态锚定豁免」：OpenAI 兼容端点版本段由 `base_url` 约定锚定（/v1），管理面路径不适用此豁免。数据面 spec 同步（见 specs delta）。

## Risks / Trade-offs

- **数据面热路径回归**：SPI 多一层 lambda 调用（每帧一次接口分发）——压测对比须守住 9,200 流零丢帧 / TTFT p99 27ms 基线；轮询循环逻辑逐行等价迁移。
- **guard 噪音**：12 impl × N 方法包装增加行数；Supplier lambda 收敛模板，重复度可控。
- **deletedRes 前端兼容**：data 从 null → 对象为纯增量；前端 fire-and-forget 不读取，零改动。
- **ChatCompletion 行为漂移**：以 wire 协议快照测试锁定（现有 e2e 步骤 3/4 + 新增断连场景对照）。
