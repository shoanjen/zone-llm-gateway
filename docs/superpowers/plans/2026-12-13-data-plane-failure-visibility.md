# 批 0 · 数据面失败可见性与流式错误语义 — 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

本项目由项目负责人指定：不使用子任务代理，按 superpowers:executing-plans 在主会话逐任务实施。

**Goal:** 让每一次数据面请求都有访问行，流式首帧前失败返回真实状态码并带 trace 头，流式中断后并发槽归还，并修掉模型清单与总览页的三处小缺陷。

**Architecture:** 应用层用例在失败出口补发计量事件，容灾引擎把每跳尝试随异常带出；流式响应头推迟到首帧就绪后由接入适配器提交；计量线程把失败行与计费行分队列处理；统计表用 0 表示无渠道。订阅被取消时两条流式路径都归还并发槽。

**Tech Stack:** Java 21、Spring Boot 3.5.6、Reactor、JUnit 5、Mockito、ArchUnit；React 18、TypeScript、vitest、testing-library。

**Spec:** `docs/superpowers/specs/2026-12-13-data-plane-failure-visibility-design.md`

## Global Constraints

- 网关继续依赖 `zone-middleware-suite`，不引入替代框架。
- 数据面 `/v1/**` 保持 OpenAI 协议，不签名。
- 不新增表、中间件、端口；访问行仍只发到 `logs/zone-llm-gateway.jsonl`。
- 请求摘要是否记录沿用全局开关 `llm-gateway.data-plane.log-summary`。
- 领域层不依赖任何框架；应用层只依赖领域接口；表对象保留 `Gw*DO` 后缀（ArchUnit 七条守护）。
- 方法入参两个及以上必须抽成单一对象；对外方法带 javadoc；service impl 公共方法套兜底 guard。
- 失败行队列容量 2,000；计量线程每轮最多处理 500 条失败行；失败行每实例每秒上限默认 200，配置键 `llm-gateway.metering.reject-lines-per-second`。
- 计费行队列容量保持 10,000。
- 别名落访问行与统计表时截断到 64 字符。
- 统计表 `gw_usage_stat_day.channel_id` 的 0 表示无渠道。
- 不在控制台增加日志检索页。
- 首帧之后的帧格式与时序不变；首帧后的中途错误仍是事件体错误、无 `[DONE]`。

## 路径与命令约定

- `S:<module>/<path>` 表示 `server/zone-llm-gateway-<module>/src/main/java/com/zone/llmgateway/<path>`。
- `T:<module>/<path>` 表示 `server/zone-llm-gateway-<module>/src/test/java/com/zone/llmgateway/<path>`。
- 单模块测试（带依赖模块）：`cd server && mvn -q -pl zone-llm-gateway-<module> -am test -Dtest='<ClassA>,<ClassB>' -Dsurefire.failIfNoSpecifiedTests=false`。预期输出末尾为 `BUILD SUCCESS`，`Failures: 0, Errors: 0`。
- 全量后端测试：`cd server && mvn -q clean test`。需要本机 MySQL 与 Redis 在运行。
- 前端单文件测试：`cd web && pnpm vitest run src/pages/Dashboard.test.tsx`。
- 提交：每个任务末尾的提交步骤只在项目负责人同意提交后执行，并且一律在分支 `batch0-failure-visibility` 上，不直接提交到 master。

## Review Focus

设计稿没有逐一写到的输入，最可能在实际使用中出问题的五种，各自已挂到对应任务的测试：

1. 请求体里没有 `model` 字段：认证后按模型不存在返回 404，失败行的别名是空串，不抛空指针（任务 3、任务 5）。
2. 未知别名超过 64 字符：访问行与统计行里的别名截断为 64，统计行写入成功（任务 3、任务 7）。
3. 首帧就绪后客户端立刻断开：取消上游、循环退出、并发槽归还（任务 5）。
4. 失败行限速跨秒后重置：下一秒的失败行仍能发出，限速不会把失败行永久关掉（任务 7）。
5. 同一应用、同一别名、同一天连续失败：累加到同一条统计行，而不是每次新建一条（任务 7）。

---

### Task 1: 领域契约：每跳尝试与显式调用模式

**Files:**
- Create: `S:domain/valueobject/UpstreamAttempt.java`
- Modify: `S:domain/GatewayException.java`
- Modify: `S:domain/event/UsageRecorded.java`
- Test: `T:domain/domain/GatewayExceptionTest.java`

**Interfaces:**
- Consumes: 无。
- Produces:
  - `public record UpstreamAttempt(Long channelId, String channelCode, String outcome, int costMs)`，`outcome` 取值 `ok`、`http_<状态码>`、`timeout`、`network`。
  - `public List<UpstreamAttempt> GatewayException.getAttempts()`，返回不可变副本，缺省为空列表。
  - `public GatewayException GatewayException.withAttempts(List<UpstreamAttempt> attempts)`，返回自身；入参为 null 时清空。
  - `UsageRecorded.callMode`，字符串 `stream` 或 `sync`。

- [ ] **Step 1: Write the failing test**

```java
class GatewayExceptionTest {

    @Test
    void newException_shouldHaveNoAttempts() {
        assertTrue(new GatewayException(GatewayErrorCode.INVALID_API_KEY, "x", "01T").getAttempts().isEmpty());
    }

    @Test
    void withAttempts_shouldCarryHopsInOrderAndReturnSameInstance() {
        GatewayException e = new GatewayException(GatewayErrorCode.ALL_CHANNELS_FAILED, "x");
        List<UpstreamAttempt> hops = List.of(
                new UpstreamAttempt(1L, "mock-a", "http_500", 3),
                new UpstreamAttempt(2L, "mock-b", "http_502", 4));
        assertSame(e, e.withAttempts(hops));
        assertEquals(hops, e.getAttempts());
    }

    @Test
    void withAttempts_null_shouldClear() {
        GatewayException e = new GatewayException(GatewayErrorCode.ALL_CHANNELS_FAILED, "x")
                .withAttempts(List.of(new UpstreamAttempt(1L, "mock-a", "http_500", 3)));
        e.withAttempts(null);
        assertTrue(e.getAttempts().isEmpty());
    }

    @Test
    void usageRecorded_shouldCarryExplicitCallMode() {
        UsageRecorded ev = UsageRecorded.builder().traceId("01T").httpStatus(200)
                .callMode("stream").createdAt(LocalDateTime.now()).build();
        assertEquals("stream", ev.getCallMode());
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd server && mvn -q -pl zone-llm-gateway-domain test -Dtest=GatewayExceptionTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 编译失败，`UpstreamAttempt` 与 `withAttempts` 不存在。

- [ ] **Step 3: Implement**
  - `UpstreamAttempt`：带上述四个组件的 record，类注释说明用途与 `outcome` 取值。
  - `GatewayException`：新增字段 `attempts`，缺省空列表；`withAttempts` 清空后追加并返回 `this`；手写 `getAttempts()` 返回 `List.copyOf`，Lombok 不再生成同名方法。三个既有构造器保持不变。
  - `UsageRecorded`：新增 `private String callMode;`。

- [ ] **Step 4: Run test to verify it passes**

Run: `cd server && mvn -q -pl zone-llm-gateway-domain test -Dtest=GatewayExceptionTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: `Tests run: 4, Failures: 0, Errors: 0`

- [ ] **Step 5: Commit**

```bash
git add server/zone-llm-gateway-domain
git commit -m "feat(domain): 网关异常携带每跳尝试，用量事件显式调用模式"
```

---

### Task 2: 容灾引擎把每跳尝试带进异常

**Files:**
- Modify: `S:service/manager/FailoverEngine.java`（`exhausted()`，以及 `runNonStream` 与 `runStream` 里抛 `BAD_REQUEST` 的两处）
- Test: `T:service/manager/FailoverEngineTest.java`

**Interfaces:**
- Consumes: `GatewayException.withAttempts`、`UpstreamAttempt`（任务 1）；既有的 `FailoverEngine.Attempt(Long channelId, String channelCode, String gwCode, int costMs)`。
- Produces: `runNonStream` 与 `runStream` 抛出的 `ALL_CHANNELS_FAILED`、`ALL_RATE_LIMITED`、`BAD_REQUEST` 三类异常，`getAttempts()` 按尝试顺序每跳一条；`无可用候选渠道` 这条异常的 `getAttempts()` 为空列表。异常消息文本不变。

- [ ] **Step 1: Write the failing tests**

```java
@Test
void runNonStream_exhausted_shouldCarryEachHopInOrder() {
    handlers.put("fakeA", call -> { throw UpstreamException.http(503, "down"); });
    handlers.put("fakeB", call -> { throw UpstreamException.http(500, "boom"); });
    GatewayException e = assertThrows(GatewayException.class, () -> engine().runNonStream(body(), "test"));
    assertEquals(List.of("ch-1", "ch-2"), e.getAttempts().stream().map(UpstreamAttempt::channelCode).toList());
    assertEquals(List.of("http_503", "http_500"), e.getAttempts().stream().map(UpstreamAttempt::outcome).toList());
}

@Test
void runNonStream_http400_shouldCarryOnlyRejectedHop() {
    handlers.put("fakeA", call -> { throw UpstreamException.http(400, "{\"error\":{\"message\":\"bad\"}}"); });
    GatewayException e = assertThrows(GatewayException.class, () -> engine().runNonStream(body(), "test"));
    assertEquals(1, e.getAttempts().size());
    assertEquals("http_400", e.getAttempts().get(0).outcome());
}

@Test
void runStream_exhausted_shouldCarryEachHopInOrder() {
    Mockito.when(upstreamRegistry.get("fakeA")).thenReturn(Optional.of(failingStreamAdapter("fakeA", 503)));
    Mockito.when(upstreamRegistry.get("fakeB")).thenReturn(Optional.of(failingStreamAdapter("fakeB", 500)));
    GatewayException e = assertThrows(GatewayException.class, () -> engine().runStream(body(), "test", 1000));
    assertEquals(List.of("ch-1", "ch-2"), e.getAttempts().stream().map(UpstreamAttempt::channelCode).toList());
}
```

`failingStreamAdapter(name, status)` 是测试类新增的私有工厂：`provider()` 返回 `name`，`complete` 抛 `UpstreamException.http(status, "down")`，`stream` 返回 `Flux.error(UpstreamException.http(status, "down"))`。

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='FailoverEngineTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 三条新测试失败，`e.getAttempts()` 为空。

- [ ] **Step 3: Implement**
  - 新增私有方法，把 `List<Attempt>` 逐条换成 `UpstreamAttempt`，字段一一对应。
  - `exhausted()`：构造异常后 `withAttempts(转换结果)`。
  - 两处 `BAD_REQUEST`：同样附带当时已记录的全部尝试。

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='FailoverEngineTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 该类全部测试通过，含原有 5 条。

- [ ] **Step 5: Commit**

```bash
git add server/zone-llm-gateway-service
git commit -m "feat(service): 容灾失败异常携带每跳尝试"
```

---

### Task 3: 管道服务：失败行记录与显式调用模式

**Files:**
- Create: `S:service/request/DataPlaneFailureCmd.java`
- Modify: `S:service/request/PipelineCall.java`
- Modify: `S:service/service/DataPlanePipelineService.java`
- Modify: `S:service/service/impl/DataPlanePipelineServiceImpl.java`
- Modify: `S:service/service/impl/PlaygroundAppServiceImpl.java`（`doChatStreaming` 构造 `PipelineCall` 之后）
- Modify: `S:infrastructure/log/StructuredLogEmitter.java:71`
- Test: `T:service/service/DataPlanePipelineServiceTest.java`
- Test: `T:infrastructure/log/StructuredLogEmitterTest.java`

**Interfaces:**
- Consumes: `GatewayException.getAttempts()`（任务 1）。
- Produces:
  - `public record DataPlaneFailureCmd(PipelineContext ctx, String path, String clientIp, String requestedModel, RuntimeException failure, boolean stream, String summary, long latencyMs)`。认证失败时 `ctx` 为 null。
  - `void DataPlanePipelineService.recordFailure(DataPlaneFailureCmd cmd)`。
  - `String PipelineCall.getCallMode()` 与 `void PipelineCall.setCallMode(String callMode)`，缺省 `sync`。

`recordFailure` 发布一条 `UsageRecorded`，字段取值：

| 字段 | 取值 |
|---|---|
| traceId | `ctx` 非空取 `ctx.traceId`；否则异常是 `GatewayException` 且带 traceId 时取它；否则空串 |
| path、clientIp | 取命令 |
| appId、apiKeyId | `ctx` 非空时取，否则 null |
| alias | `requestedModel` 为 null 时为空串，否则截断到 64 字符 |
| httpStatus、gwCode | 异常是 `GatewayException` 时取其错误码；否则 500 与 `internal_error` |
| routeId、routeSource、channelId、upstreamModel | null |
| promptTokens、completionTokens、totalTokens | 0 |
| cost | 0 |
| estimated | false |
| attemptsJson | 每跳 `{"channel","code","costMs"}` 的数组 JSON；非 `GatewayException` 时为 `[]` |
| retried | 尝试数减一，最小 0 |
| summary、latencyMs、createdAt | 取命令；`createdAt` 为当前时间 |
| callMode | `stream` 为 true 时 `stream`，否则 `sync` |

该方法不累加配额。

- [ ] **Step 1: Write the failing tests**

在 `DataPlanePipelineServiceTest` 追加三条，并给两条既有测试补断言：

```java
@Test
void recordFailure_exhausted_shouldPublishZeroTokenLineWithAttempts() {
    GatewayException failure = new GatewayException(GatewayErrorCode.ALL_CHANNELS_FAILED, "x").withAttempts(List.of(
            new UpstreamAttempt(1L, "mock-01", "http_500", 3),
            new UpstreamAttempt(2L, "mock-02", "http_502", 4)));
    pipeline.recordFailure(new DataPlaneFailureCmd(ctx(), "/v1/chat/completions", "10.0.0.1",
            "test-alias", failure, true, "摘要", 88));
    ArgumentCaptor<UsageRecorded> cap = ArgumentCaptor.forClass(UsageRecorded.class);
    verify(events).publishEvent(cap.capture());
    UsageRecorded ev = cap.getValue();
    assertEquals(502, ev.getHttpStatus());
    assertEquals("all_channels_failed", ev.getGwCode());
    assertEquals(0, ev.getTotalTokens());
    assertEquals(BigDecimal.ZERO, ev.getCost());
    assertEquals("stream", ev.getCallMode());
    assertEquals(1, ev.getRetried());
    assertTrue(ev.getAttemptsJson().contains("http_502"));
    assertEquals(1L, ev.getAppId());
    assertEquals("摘要", ev.getSummary());
    assertEquals("test-alias", ev.getAlias());
    verify(quotaRepository, never()).record(anyLong(), anyLong());
}

@Test
void recordFailure_authFailure_shouldOmitAppAndUseFailureTraceId() {
    GatewayException failure = new GatewayException(GatewayErrorCode.INVALID_API_KEY, "Invalid API key provided", "01AUTH");
    pipeline.recordFailure(new DataPlaneFailureCmd(null, "/v1/chat/completions", "10.0.0.9",
            "glm-4-flash", failure, false, null, 0));
    ArgumentCaptor<UsageRecorded> cap = ArgumentCaptor.forClass(UsageRecorded.class);
    verify(events).publishEvent(cap.capture());
    UsageRecorded ev = cap.getValue();
    assertEquals("01AUTH", ev.getTraceId());
    assertNull(ev.getAppId());
    assertNull(ev.getApiKeyId());
    assertEquals("10.0.0.9", ev.getClientIp());
    assertEquals(401, ev.getHttpStatus());
    assertEquals("invalid_api_key", ev.getGwCode());
    assertEquals("sync", ev.getCallMode());
    assertEquals("[]", ev.getAttemptsJson());
}

@Test
void recordFailure_missingModelOrOtherFailure_shouldUseEmptyAliasAndInternalError() {
    pipeline.recordFailure(new DataPlaneFailureCmd(null, "/v1/chat/completions", "10.0.0.9",
            null, new IllegalStateException("boom"), false, null, 5));
    ArgumentCaptor<UsageRecorded> cap = ArgumentCaptor.forClass(UsageRecorded.class);
    verify(events).publishEvent(cap.capture());
    assertEquals("", cap.getValue().getAlias());
    assertEquals(500, cap.getValue().getHttpStatus());
    assertEquals("internal_error", cap.getValue().getGwCode());

    pipeline.recordFailure(new DataPlaneFailureCmd(null, "/v1/chat/completions", "10.0.0.9",
            "x".repeat(100), new IllegalStateException("boom"), false, null, 5));
    verify(events, times(2)).publishEvent(cap.capture());
    assertEquals(64, cap.getValue().getAlias().length());
}
```

既有测试的改动：

- `runNonStream_shouldPublishMeteringAndRecordQuota` 末尾加 `assertEquals("sync", ev.getCallMode());`
- `runStreamDetailed_shouldAggregateUsageAndMeta` 里把 `new PipelineCall(ctx, new JSONObject())` 改为先建对象再 `call.setCallMode("stream")`，捕获事件后断言 `assertEquals("stream", ev.getCallMode());`

`StructuredLogEmitterTest` 的 `event(status, stream)` 构造器补 `.callMode(stream ? "stream" : "sync")`，两条既有断言保持不变。

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='DataPlanePipelineServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 编译失败，`DataPlaneFailureCmd`、`recordFailure`、`setCallMode` 不存在。

- [ ] **Step 3: Implement**
  - `DataPlaneFailureCmd`：上述 record，注释说明各组件。
  - `PipelineCall`：新增 `callMode` 字段，缺省 `sync`，访问器与 `summary` 同风格。
  - `DataPlanePipelineService`：新增 `recordFailure`，javadoc 写明用途、`@param`，`@throws` 不写（本方法不抛定码异常）。
  - `DataPlanePipelineServiceImpl`：实现 `doRecordFailure` 并套 `guardRun`；`publishMetering` 里 `callMode` 改读 `call.getCallMode()`。
  - `PlaygroundAppServiceImpl.doChatStreaming`：构造 `PipelineCall` 后 `call.setCallMode("stream")`。
  - `StructuredLogEmitter.emitAccess`：`line.put("callMode", nullToBlank(ev.getCallMode()))`。

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='DataPlanePipelineServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Run: `cd server && mvn -q -pl zone-llm-gateway-infrastructure -am test -Dtest='StructuredLogEmitterTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 两个类全部通过。

- [ ] **Step 5: Commit**

```bash
git add server/zone-llm-gateway-service server/zone-llm-gateway-infrastructure
git commit -m "feat(service): 管道服务记录失败访问行，调用模式显式化"
```

---

### Task 4: 接入适配器：响应头推迟提交

**Files:**
- Modify: `S:service/service/DataPlaneStreamSink.java`
- Modify: `S:web/controller/dataplane/DataPlaneSseSink.java`
- Modify: `S:web/controller/dataplane/ChatCompletionController.java:60-67`
- Test: `T:web/controller/dataplane/DataPlaneSseSinkTest.java`

**Interfaces:**
- Consumes: 无。
- Produces:

```java
public interface DataPlaneStreamSink {
    void open(String traceId);        // 首帧就绪后调用一次：提交 SSE 响应头
    boolean onFrame(String payload);  // 未 open 时返回 false
    void onError(String errorJson);
    boolean isBroken();
    void close();

    default void onReady(String traceId) { open(traceId); }   // 过渡桥接：任务 5 改完调用点后删除
}
```

`DataPlaneSseSink` 的构造器改为只接收 `HttpServletResponse`，writer 在 `open` 里取得。`open` 设置：状态 200、`Content-Type: text/event-stream;charset=UTF-8`、`Cache-Control: no-cache`、`X-Accel-Buffering: no`、`X-Gw-Trace-Id`，然后取得 writer 并 flush。

- [ ] **Step 1: Write the failing test**

```java
class DataPlaneSseSinkTest {

    @Test
    void onFrame_beforeOpen_shouldWriteNothingAndReturnFalse() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        DataPlaneSseSink sink = new DataPlaneSseSink(response);
        assertFalse(sink.onFrame("{\"a\":1}"));
        assertEquals("", response.getContentAsString());
        assertFalse(response.containsHeader("X-Gw-Trace-Id"));
        assertFalse(response.containsHeader("Content-Type"));
    }

    @Test
    void open_shouldSetSseHeadersAndTraceId() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        new DataPlaneSseSink(response).open("01T");
        assertEquals(200, response.getStatus());
        assertEquals("text/event-stream;charset=UTF-8", response.getContentType());
        assertEquals("no-cache", response.getHeader("Cache-Control"));
        assertEquals("no", response.getHeader("X-Accel-Buffering"));
        assertEquals("01T", response.getHeader("X-Gw-Trace-Id"));
    }

    @Test
    void frames_afterOpen_shouldBeWrittenAsDataLinesUntilClose() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        DataPlaneSseSink sink = new DataPlaneSseSink(response);
        sink.open("01T");
        assertTrue(sink.onFrame("{\"a\":1}"));
        assertTrue(sink.onFrame("[DONE]"));
        sink.close();
        sink.close();
        assertTrue(sink.onFrame("late"));
        assertEquals("data: {\"a\":1}\n\ndata: [DONE]\n\n", response.getContentAsString());
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd server && mvn -q -pl zone-llm-gateway-web -am test -Dtest='DataPlaneSseSinkTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 编译失败，构造器与 `open` 签名不符。

- [ ] **Step 3: Implement**
  - `DataPlaneStreamSink`：新增 `open`，javadoc 为「首帧就绪后调用一次，接入层此时提交响应头并写 `X-Gw-Trace-Id`」；`onFrame` 注释补「未 open 时返回 false」；`onReady` 改为 `default` 方法，方法体只调用 `open`，javadoc 标明是过渡桥接。
  - `DataPlaneSseSink`：按接口实现；`writer` 字段在 `open` 里赋值；`close` 在未 `open` 过时也要把关闭标志置位。
  - `ChatCompletionController.streamChat`：不再设置 Content-Type、不再取 writer 与 flush，方法体只剩 `chatAppService.chatStreaming(cmd, body, new DataPlaneSseSink(response));`。应用层此刻仍经 `onReady` 桥接调用，行为与改动前相同。

- [ ] **Step 4: Run test to verify it passes**

Run: `cd server && mvn -q -pl zone-llm-gateway-web -am test -Dtest='DataPlaneSseSinkTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: `Tests run: 3, Failures: 0, Errors: 0`，service 与 web 模块均编译通过。

- [ ] **Step 5: Commit**

```bash
git add server/zone-llm-gateway-service server/zone-llm-gateway-web
git commit -m "refactor(web): 数据面流式适配器推迟提交响应头"
```

---

### Task 5: 数据面用例：失败出口补发、流式时序重排、断开后退出循环

**Files:**
- Modify: `S:service/service/DataPlaneChatAppService.java`（`chatStreaming` 的 javadoc）
- Modify: `S:service/service/impl/DataPlaneChatAppServiceImpl.java`
- Test: `T:service/service/DataPlaneChatAppServiceTest.java`

**Interfaces:**
- Consumes: `DataPlaneFailureCmd`、`DataPlanePipelineService.recordFailure`、`PipelineCall.setCallMode`（任务 3）；`DataPlaneStreamSink.open`（任务 4）。
- Produces:
  - `chatOnce`：失败时恰好调用一次 `recordFailure`，然后原样抛出；成功时不调用。
  - `chatStreaming`：`sink.open(ctx.traceId)` 恰好调用一次，在 `pipeline.runStream` 返回之后、第一个 `onFrame` 之前；`open` 之前的任何失败都走 `recordFailure` 后抛出，sink 不被触碰；`open` 之后的异常仍写事件体错误并关闭；客户端断开时取消上游、结束等待循环、关闭流。

方法骨架：

```java
private void doChatOnce(DataPlaneChatCmd cmd, JSONObject body) {
    PipelineContext ctx = authenticateOrRecord(cmd, body, false);
    PipelineCall call = newCallWithSummary(ctx, body);
    pipeline.checkGovernance(ctx);
    try {
        // 原有：runNonStream → NonStreamChatResult
    } catch (RuntimeException e) {
        recordFailure(ctx, cmd, body, call, e, false);
        throw e;
    } finally {
        pipeline.releaseConcurrency(ctx);
    }
}

private void doChatStreaming(DataPlaneChatCmd cmd, JSONObject body, DataPlaneStreamSink sink) {
    PipelineContext ctx = authenticateOrRecord(cmd, body, true);
    PipelineCall call = newCallWithSummary(ctx, body);
    call.setCallMode("stream");
    Flux<UpstreamFrame> frames;
    try {
        pipeline.checkGovernance(ctx);
        frames = pipeline.runStream(call);          // 首帧就绪或抛出
    } catch (RuntimeException e) {
        recordFailure(ctx, cmd, body, call, e, true);
        pipeline.releaseConcurrency(ctx);
        throw e;
    }
    sink.open(ctx.getTraceId());                    // 此刻才提交响应头
    try {
        pump(frames, sink);                         // 订阅、断连轮询、中途错误事件、close
    } finally {
        pipeline.releaseConcurrency(ctx);
    }
}
```

- `authenticateOrRecord(cmd, body, stream)`：认证抛出任何 `RuntimeException` 时，以 `ctx = null`、`summary = null`、`latencyMs = 0` 记一条失败行后原样抛出。
- `recordFailure(ctx, cmd, body, call, failure, stream)`：组装 `DataPlaneFailureCmd(ctx, ctx.getPath(), ctx.getClientIp(), body.getString("model"), failure, stream, call.getSummary(), ctx.elapsedMs())` 后调用 `pipeline.recordFailure`。
- `pump(frames, sink)`：承接原有的订阅、300ms 轮询、中途错误事件与关闭。写出失败或探测到断连而取消上游时，同时让等待循环结束。

- [ ] **Step 1: Write the failing tests**

```java
class DataPlaneChatAppServiceTest {

    private final DataPlaneAuthService authService = mock(DataPlaneAuthService.class);
    private final DataPlanePipelineService pipeline = mock(DataPlanePipelineService.class);
    private final DataPlaneChatAppService app = new DataPlaneChatAppServiceImpl(authService, pipeline, new GatewayProperties());

    /** 记录调用顺序的 sink。 */
    private static final class RecordingSink implements DataPlaneStreamSink {
        final List<String> calls = new ArrayList<>();
        boolean acceptFrames = true;
        @Override public void open(String traceId) { calls.add("open:" + traceId); }
        @Override public boolean onFrame(String payload) { calls.add("frame:" + payload); return acceptFrames; }
        @Override public void onError(String errorJson) { calls.add("error"); }
        @Override public boolean isBroken() { return false; }
        @Override public void close() { calls.add("close"); }
    }

    private static PipelineContext ctx() {
        App app = new App();
        app.setId(1L);
        app.setAppCode("it");
        app.setStatus(1);
        return PipelineContext.builder().traceId("01T").app(app).apiKeyId(7L).clientIp("10.0.0.1")
                .alias("test-alias").path("/v1/chat/completions")
                .startTimeMs(System.currentTimeMillis() - 20).build();
    }

    private static DataPlaneChatCmd cmd() { return new DataPlaneChatCmd("Bearer sk-llm-x", "10.0.0.1", "/v1/chat/completions"); }

    private static JSONObject body(boolean stream) {
        return new JSONObject()
                .fluentPut("model", "test-alias")
                .fluentPut("messages", new JSONArray().fluentAdd(new JSONObject()
                        .fluentPut("role", "user").fluentPut("content", "hi")))
                .fluentPut("stream", stream);
    }

    private static GatewayException unauthorized() { return new GatewayException(GatewayErrorCode.INVALID_API_KEY, "Invalid API key provided", "01T"); }

    /** 运行并断言抛出的 GatewayException 带指定错误码。 */
    private static void assertCode(Runnable action, String code) {
        GatewayException e = assertThrows(GatewayException.class, action::run);
        assertEquals(code, e.getErrorCode().code());
    }

    @Test
    void chatOnce_authFailure_shouldRecordFailureWithoutContextAndRethrow() {
        when(authService.authenticate(any())).thenThrow(unauthorized());
        assertCode(() -> app.chatOnce(cmd(), body(false)), "invalid_api_key");
        ArgumentCaptor<DataPlaneFailureCmd> cap = ArgumentCaptor.forClass(DataPlaneFailureCmd.class);
        verify(pipeline).recordFailure(cap.capture());
        assertNull(cap.getValue().ctx());
        assertEquals("test-alias", cap.getValue().requestedModel());
        assertFalse(cap.getValue().stream());
        verify(pipeline, never()).checkGovernance(any());
    }

    @Test
    void chatOnce_missingModelAndAuthFailure_shouldRecordNullModel() {
        when(authService.authenticate(any())).thenThrow(unauthorized());
        JSONObject body = new JSONObject().fluentPut("messages", new JSONArray());
        assertThrows(GatewayException.class, () -> app.chatOnce(cmd(), body));
        ArgumentCaptor<DataPlaneFailureCmd> cap = ArgumentCaptor.forClass(DataPlaneFailureCmd.class);
        verify(pipeline).recordFailure(cap.capture());
        assertNull(cap.getValue().requestedModel());
    }

    @Test
    void chatOnce_governanceReject_shouldRecordFailureWithSummary() {
        PipelineContext ctx = ctx();
        when(authService.authenticate(any())).thenReturn(ctx);
        doThrow(new GatewayException(GatewayErrorCode.RATE_LIMITED, "rate limit exceeded"))
                .when(pipeline).checkGovernance(any());
        assertCode(() -> app.chatOnce(cmd(), body(false)), "rate_limit_exceeded");
        ArgumentCaptor<DataPlaneFailureCmd> cap = ArgumentCaptor.forClass(DataPlaneFailureCmd.class);
        verify(pipeline).recordFailure(cap.capture());
        assertSame(ctx, cap.getValue().ctx());
        assertNotNull(cap.getValue().summary());             // 摘要开关缺省开
        verify(pipeline).releaseConcurrency(any());
    }

    @Test
    void chatOnce_exhausted_shouldRecordFailureAndRethrow() {
        when(authService.authenticate(any())).thenReturn(ctx());
        GatewayException exhausted = new GatewayException(GatewayErrorCode.ALL_CHANNELS_FAILED, "x")
                .withAttempts(List.of(new UpstreamAttempt(1L, "mock-a", "http_500", 3)));
        when(pipeline.runNonStream(any())).thenThrow(exhausted);
        assertCode(() -> app.chatOnce(cmd(), body(false)), "all_channels_failed");
        ArgumentCaptor<DataPlaneFailureCmd> cap = ArgumentCaptor.forClass(DataPlaneFailureCmd.class);
        verify(pipeline).recordFailure(cap.capture());
        assertSame(exhausted, cap.getValue().failure());
        assertEquals("/v1/chat/completions", cap.getValue().path());
        assertTrue(cap.getValue().latencyMs() >= 0);
    }

    @Test
    void chatOnce_success_shouldNotRecordFailure() {
        when(authService.authenticate(any())).thenReturn(ctx());
        when(pipeline.runNonStream(any())).thenReturn(
                new DataPlanePipelineService.NonStreamResult(new JSONObject(), "mock-b", "2", 1, "01T"));
        app.chatOnce(cmd(), body(false));
        verify(pipeline, never()).recordFailure(any());
    }

    @Test
    void chatStreaming_authFailure_shouldNeverOpenSink() {
        when(authService.authenticate(any())).thenThrow(unauthorized());
        RecordingSink sink = new RecordingSink();
        assertThrows(GatewayException.class, () -> app.chatStreaming(cmd(), body(true), sink));
        assertEquals(List.of(), sink.calls);
        ArgumentCaptor<DataPlaneFailureCmd> cap = ArgumentCaptor.forClass(DataPlaneFailureCmd.class);
        verify(pipeline).recordFailure(cap.capture());
        assertTrue(cap.getValue().stream());
        verify(pipeline, never()).releaseConcurrency(any());
    }

    @Test
    void chatStreaming_preFirstFrameFailure_shouldNeverOpenSinkAndRelease() {
        when(authService.authenticate(any())).thenReturn(ctx());
        when(pipeline.runStream(any())).thenThrow(
                new GatewayException(GatewayErrorCode.ALL_RATE_LIMITED, "exhausted"));
        RecordingSink sink = new RecordingSink();
        assertCode(() -> app.chatStreaming(cmd(), body(true), sink), "all_channels_rate_limited");
        assertEquals(List.of(), sink.calls);
        verify(pipeline).recordFailure(any());
        verify(pipeline).releaseConcurrency(any());
    }

    @Test
    void chatStreaming_success_shouldOpenBeforeFramesAndCloseAfterDone() {
        when(authService.authenticate(any())).thenReturn(ctx());
        when(pipeline.runStream(any())).thenReturn(Flux.just(
                new UpstreamFrame("a", false, null, null),
                new UpstreamFrame("[DONE]", true, null, null)));
        RecordingSink sink = new RecordingSink();
        app.chatStreaming(cmd(), body(true), sink);
        assertEquals(List.of("open:01T", "frame:a", "frame:[DONE]", "close"), sink.calls);
        verify(pipeline, never()).recordFailure(any());
        verify(pipeline).releaseConcurrency(any());
    }

    @Test
    void chatStreaming_clientDisconnect_shouldCancelUpstreamAndRelease() {
        when(authService.authenticate(any())).thenReturn(ctx());
        when(pipeline.runStream(any())).thenReturn(Flux.just(
                new UpstreamFrame("a", false, null, null),
                new UpstreamFrame("b", false, null, null)));
        RecordingSink sink = new RecordingSink();
        sink.acceptFrames = false;
        // 改动前循环不会退出，这里用超时把「挂住」变成明确的失败
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> app.chatStreaming(cmd(), body(true), sink));
        assertEquals(List.of("open:01T", "frame:a", "close"), sink.calls);
        verify(pipeline).releaseConcurrency(any());
    }

    @Test
    void chatStreaming_midStreamError_shouldEmitErrorEventAndClose() {
        when(authService.authenticate(any())).thenReturn(ctx());
        when(pipeline.runStream(any())).thenReturn(Flux.error(new IllegalStateException("boom")));
        RecordingSink sink = new RecordingSink();
        app.chatStreaming(cmd(), body(true), sink);
        assertEquals(List.of("open:01T", "error", "close"), sink.calls);
        verify(pipeline).releaseConcurrency(any());
    }
}
```

`assertCode` 是测试类里的私有助手，代码见上方夹具。

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='DataPlaneChatAppServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: `chatStreaming_clientDisconnect_shouldCancelUpstreamAndRelease` 以 5 秒超时失败（循环不退出）；认证失败、治理拒绝、容灾穷尽、缺 model 四条 `chatOnce` 用例与 `chatStreaming_authFailure`、`chatStreaming_preFirstFrameFailure` 两条失败（失败行没有被记录，`open` 在首帧就绪前就被调用）。`chatOnce_success`、`chatStreaming_success`、`chatStreaming_midStreamError` 三条是回归保护，改动前即通过。

- [ ] **Step 3: Implement**
  - `DataPlaneChatAppService.chatStreaming` 的 javadoc：把「首帧前失败同样走 error 事件」改为「首帧前失败按状态码抛出，由异常处理器返回 OpenAI 错误体」。
  - `DataPlaneChatAppServiceImpl`：按上面的骨架重写 `doChatOnce` 与 `doChatStreaming`；调用点从 `onReady` 改为 `open` 并移到 `runStream` 返回之后；`open` 之后的异常分支保留事件体写法；新增三个私有方法。
  - `DataPlaneStreamSink`：删除 `onReady` 过渡桥接（任务 4 引入），`onReady` 在主代码与测试里不再出现。

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='DataPlaneChatAppServiceTest,DataPlanePipelineServiceTest,FailoverEngineTest' -Dsurefire.failIfNoSpecifiedTests=false`
Run: `cd server && mvn -q -pl zone-llm-gateway-web -am test -Dtest='DataPlaneSseSinkTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 全部通过；`DataPlaneChatAppServiceTest` 为 `Tests run: 10`。

- [ ] **Step 5: Commit**

```bash
git add server/zone-llm-gateway-service
git commit -m "fix(service): 数据面失败请求补发访问行，流式响应头推迟提交，断开后退出循环并归还并发槽"
```

---

### Task 6: Playground 用例：断开后释放并发槽

**Files:**
- Modify: `S:service/service/impl/PlaygroundAppServiceImpl.java`（`doChatStreaming` 的订阅链）
- Test: `T:service/service/PlaygroundAppServiceTest.java`

**Interfaces:**
- Consumes: 既有 `DataPlanePipelineService.runStreamDetailed`、`releaseConcurrency`、`StreamRun`。
- Produces: `chatStreaming` 在上游完成、出错、被取消三种结束时各归还一次并发槽，合计恰好一次。

- [ ] **Step 1: Write the failing tests**

```java
class PlaygroundAppServiceTest {

    private final DataPlanePipelineService pipeline = mock(DataPlanePipelineService.class);
    private final GatewayConfigRepository config = mock(GatewayConfigRepository.class);
    private final PlaygroundAppService playground = new PlaygroundAppServiceImpl(pipeline, config);

    @BeforeEach
    void seedPlaygroundApp() {
        App app = new App();
        app.setId(9L);
        app.setAppCode("playground");
        app.setStatus(1);
        when(config.snapshot()).thenReturn(new ConfigSnapshot(
                Map.of(), Map.of(), Map.of(), Map.of(), Map.of(9L, app), Map.of(), List.of()));
    }

    private static PlaygroundChatReq req() { /* model "test-alias"，stream true，messages 一条用户消息 */ }
    private static UpstreamFrame delta(String s) { return new UpstreamFrame(s, false, null, null); }

    @Test
    void chatStreaming_clientDisconnect_shouldReleaseConcurrencyOnce() {
        Flux<UpstreamFrame> frames = Flux.concat(Flux.just(delta("a")), Flux.never());
        when(pipeline.runStreamDetailed(any())).thenReturn(new DataPlanePipelineService.StreamRun(
                frames, new AtomicReference<>(Map.of()), new CompletableFuture<>()));
        PlaygroundStreamSink sink = mock(PlaygroundStreamSink.class);
        doThrow(new java.io.UncheckedIOException(new java.io.IOException("closed"))).when(sink).onFrame(any());

        playground.chatStreaming(req(), sink);

        verify(pipeline, timeout(2000).times(1)).releaseConcurrency(any());
    }

    @Test
    void chatStreaming_completed_shouldReleaseConcurrencyExactlyOnce() {
        CompletableFuture<Map<String, Object>> meta = new CompletableFuture<>();
        meta.complete(Map.of("channel", "mock-b"));
        when(pipeline.runStreamDetailed(any())).thenReturn(new DataPlanePipelineService.StreamRun(
                Flux.just(delta("a"), new UpstreamFrame("[DONE]", true, null, null)), new AtomicReference<>(Map.of()), meta));
        PlaygroundStreamSink sink = mock(PlaygroundStreamSink.class);

        playground.chatStreaming(req(), sink);

        verify(pipeline, after(800).times(1)).releaseConcurrency(any());
        verify(sink, timeout(2000)).onComplete();
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='PlaygroundAppServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: `chatStreaming_clientDisconnect_shouldReleaseConcurrencyOnce` 失败，`releaseConcurrency` 一次都没被调用。

- [ ] **Step 3: Implement**
  - 订阅链改为 `run.frames().doFinally(signal -> release.run()).subscribe(...)`。
  - 完成回调与出错回调里原有的 `release.run()` 保留，由 `released` 标志去重。
  - 不改动事件时序。

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='PlaygroundAppServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: `Tests run: 2, Failures: 0, Errors: 0`

- [ ] **Step 5: Commit**

```bash
git add server/zone-llm-gateway-service
git commit -m "fix(service): Playground 流式断开时归还并发槽"
```

---

### Task 7: 计量线程：失败行独立队列与限速，统计口径

**Files:**
- Modify: `S:infrastructure/meter/MeterCollector.java`
- Modify: `S:infrastructure/gateway/PlatformAccessQueryImpl.java`（`dailyAggregation` 的 SQL）
- Modify: `S:common/config/GatewayProperties.java`（`Metering` 内部类）
- Modify: `S:domain/repository/MeteringRepository.java`
- Modify: `S:service/response/MonitorSnapshotRes.java`
- Modify: `S:service/service/impl/MonitorAppServiceImpl.java`
- Modify: `server/zone-llm-gateway-bootstrap/src/main/resources/application.yml`（`llm-gateway` 下新增 `metering` 段）
- Test: `T:infrastructure/meter/MeterAndAggregationTest.java`
- Test: `T:infrastructure/gateway/PlatformAccessQueryImplTest.java`

**Interfaces:**
- Consumes: `UsageRecorded`（任务 1）。
- Produces:

```java
public interface MeteringRepository {
    long droppedCount();            // 计费行队列满累计丢弃
    long droppedFailureCount();     // 失败行队列满累计丢弃
    long suppressedFailureCount();  // 失败行超每秒上限累计抑制
}
```

`MonitorSnapshotRes` 在 `meterDropped` 之后新增两个 long 组件：`failureLinesDropped`、`failureLinesSuppressed`。`GatewayProperties.Metering` 新增 `int rejectLinesPerSecond = 200`。

计量线程的行为：

- `onUsageRecorded`：先记监控窗口；状态码大于等于 400 的事件进失败行队列，满了丢弃并计数；其余进计费行队列，满了丢弃并计数。
- 计量循环每轮：先从计费行队列取一批（最多 100 条）处理；再从失败行队列取最多 500 条，逐条先取每秒许可，取不到则抑制计数加一并跳过，取到则发射访问行，且 `appId` 非空时累加统计。
- 每秒许可是固定窗口：每秒最多 `rejectLinesPerSecond` 条，不跨秒累积。
- 循环在停止且两个队列都清空后退出。
- 统计累加：`channelId` 为 null 时按 0 查询和写入；`appId` 为 null 时跳过。

夜间重算 SQL：`WHERE` 里追加 `AND JSONExtractInt(attrs, 'appId') > 0`。其余不变。

- [ ] **Step 1: Write the failing tests**

在 `MeterAndAggregationTest` 追加四条。`event(status, channelId)` 是新增的重载：构造一条 `alias` 为 64 个字符、`channelId` 可为 null、token 三项为 0、`latencyMs` 为 10 的事件。

```java
@Test
void collector_failureLine_shouldEmitAndCountAsFailureWithChannelZero() {
    StructuredLogEmitter emitter = mock(StructuredLogEmitter.class);
    GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
    when(statMapper.selectOne(any())).thenReturn(null);
    MeterCollector collector = new MeterCollector(emitter, statMapper, new GatewayProperties(), new MeterWindow());
    collector.start();
    try {
        collector.onUsageRecorded(event(502, null));
        ArgumentCaptor<GwUsageStatDayDO> cap = ArgumentCaptor.forClass(GwUsageStatDayDO.class);
        verify(statMapper, timeout(3000)).insert(cap.capture());
        assertEquals(0L, cap.getValue().getChannelId());
        assertEquals(64, cap.getValue().getAlias().length());
        assertEquals(1, cap.getValue().getRequestCount());
        assertEquals(0, cap.getValue().getSuccessCount());
        verify(emitter, timeout(3000)).emitAccess(any());
    } finally {
        collector.stop();
    }
}

@Test
void collector_failureFlood_shouldNotDropBillableLines() {
    GatewayProperties props = new GatewayProperties();
    props.getMetering().setRejectLinesPerSecond(50);
    StructuredLogEmitter emitter = mock(StructuredLogEmitter.class);
    GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
    when(statMapper.selectOne(any())).thenReturn(null);
    MeterCollector collector = new MeterCollector(emitter, statMapper, props, new MeterWindow());
    collector.start();
    try {
        for (int i = 0; i < 3_000; i++) collector.onUsageRecorded(event(429, 1L));
        for (int i = 0; i < 20; i++) collector.onUsageRecorded(event(200, 1L));
        ArgumentCaptor<UsageRecorded> cap = ArgumentCaptor.forClass(UsageRecorded.class);
        verify(emitter, timeout(5000).atLeast(20)).emitAccess(cap.capture());
        long billable = cap.getAllValues().stream().filter(e -> e.getHttpStatus() < 400).count();
        long failures = cap.getAllValues().size() - billable;
        assertEquals(20, billable);
        assertTrue(failures <= 50);
        assertEquals(0, collector.droppedCount());
        assertTrue(collector.droppedFailureCount() >= 1_000);
        assertTrue(collector.suppressedFailureCount() > 0);
    } finally {
        collector.stop();
    }
}

@Test
void collector_failureLineCap_shouldResetNextSecond() {
    GatewayProperties props = new GatewayProperties();
    props.getMetering().setRejectLinesPerSecond(2);
    StructuredLogEmitter emitter = mock(StructuredLogEmitter.class);
    GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
    when(statMapper.selectOne(any())).thenReturn(null);
    MeterCollector collector = new MeterCollector(emitter, statMapper, props, new MeterWindow());
    collector.start();
    try {
        for (int i = 0; i < 5; i++) collector.onUsageRecorded(event(429, 1L));
        ArgumentCaptor<UsageRecorded> cap = ArgumentCaptor.forClass(UsageRecorded.class);
        verify(emitter, after(500).times(2)).emitAccess(cap.capture());
        Thread.sleep(1_100 - System.currentTimeMillis() % 1_000 + 100);
        collector.onUsageRecorded(event(429, 1L));
        verify(emitter, timeout(2000).times(3)).emitAccess(cap.capture());
    } finally {
        collector.stop();
    }
}

@Test
void collector_repeatedFailures_shouldAccumulateOnOneStatRow() {
    StructuredLogEmitter emitter = mock(StructuredLogEmitter.class);
    GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
    GwUsageStatDayDO existing = new GwUsageStatDayDO();
    existing.setRequestCount(3);
    existing.setSuccessCount(3);
    existing.setChannelId(0L);
    existing.setCost(java.math.BigDecimal.ZERO);
    when(statMapper.selectOne(any())).thenReturn(existing);
    MeterCollector collector = new MeterCollector(emitter, statMapper, new GatewayProperties(), new MeterWindow());
    collector.start();
    try {
        collector.onUsageRecorded(event(429, null));
        ArgumentCaptor<GwUsageStatDayDO> cap = ArgumentCaptor.forClass(GwUsageStatDayDO.class);
        verify(statMapper, timeout(3000)).updateById(cap.capture());
        assertEquals(4, cap.getValue().getRequestCount());
        assertEquals(3, cap.getValue().getSuccessCount());
        assertEquals(0L, cap.getValue().getChannelId());
        verify(statMapper, never()).insert(any());
    } finally {
        collector.stop();
    }
}
```

新建 `PlatformAccessQueryImplTest`：用 `com.sun.net.httpserver.HttpServer` 在 `127.0.0.1` 随机端口起服务，记录收到的 `query` 参数原文并返回 `{"meta":[],"data":[],"rows":0}`。

```java
@Test
void dailyAggregation_shouldOnlyQueryRowsWithApp() {
    LocalDate date = LocalDate.of(2026, 12, 12);
    List<PlatformAccessQuery.AccessDailyRow> rows = query.dailyAggregation(date);
    assertTrue(rows.isEmpty());
    assertTrue(capturedSql.contains("JSONExtractInt(attrs, 'appId') > 0"));
    assertTrue(capturedSql.contains("path = '/v1/chat/completions'"));
    assertTrue(capturedSql.contains("toDate(time) = '2026-12-12'"));
}

@Test
void dailyAggregation_shouldReadMissingChannelAsZero() {
    // 服务返回一行 data：{"appId":"1","alias":"a","channelId":null,"requestCount":"2","successCount":"0",
    //   "promptTokens":"0","completionTokens":"0","totalTokens":"0","cost":"0","ttftAvgMs":null,"latencyAvgMs":"10"}
    assertEquals(0L, query.dailyAggregation(LocalDate.of(2026, 12, 12)).get(0).channelId());
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd server && mvn -q -pl zone-llm-gateway-infrastructure -am test -Dtest='MeterAndAggregationTest,PlatformAccessQueryImplTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 编译失败，`setRejectLinesPerSecond`、`droppedFailureCount` 不存在；`PlatformAccessQueryImplTest` 两条失败。

- [ ] **Step 3: Implement**
  - `GatewayProperties.Metering`：新增 `rejectLinesPerSecond`，缺省 200，带注释。
  - `application.yml`：`llm-gateway` 下新增 `metering.reject-lines-per-second: 200`，带注释。
  - `MeteringRepository`：新增两个方法及 javadoc。
  - `MonitorSnapshotRes`：新增两个组件；`MonitorAppServiceImpl` 传入对应取值。
  - `MeterCollector`：按「计量线程的行为」实现，三个队列相关常量用命名常量。
  - `PlatformAccessQueryImpl`：SQL 追加条件。

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd server && mvn -q -pl zone-llm-gateway-infrastructure -am test -Dtest='MeterAndAggregationTest,PlatformAccessQueryImplTest' -Dsurefire.failIfNoSpecifiedTests=false`
Run: `cd server && mvn -q -pl zone-llm-gateway-service -am compile`
Expected: 第一条全部通过；第二条 `BUILD SUCCESS`（监控快照新增的两个组件编译无误）。

- [ ] **Step 5: Commit**

```bash
git add server/zone-llm-gateway-infrastructure server/zone-llm-gateway-common server/zone-llm-gateway-domain server/zone-llm-gateway-service server/zone-llm-gateway-bootstrap/src/main/resources/application.yml
git commit -m "feat(infra): 失败行独立队列与限速，统计表无渠道记 0"
```

---

### Task 8: 模型清单补 created，按渠道统计排除无渠道

**Files:**
- Modify: `S:service/service/impl/ModelQueryServiceImpl.java`（`modelEntry`）
- Modify: `S:service/service/impl/StatsServiceImpl.java`（`byChannel`）
- Test: `T:service/service/ModelQueryServiceTest.java`
- Test: `T:service/service/StatsServiceTest.java`

**Interfaces:**
- Consumes: 既有 `ModelQueryService.listModels`、`modelDetail`；`StatsService.byChannel(RangeReq)`；`UsageStatDay.getChannelId()`。
- Produces: 模型对象新增整数 `created`，取服务启动时间的 Unix 秒，列表与详情共用；`byChannel` 不返回渠道为 null 或 0 的行。

- [ ] **Step 1: Write the failing tests**

```java
class ModelQueryServiceTest {

    private final DataPlaneAuthService auth = mock(DataPlaneAuthService.class);
    private final GatewayConfigRepository config = mock(GatewayConfigRepository.class);
    private final ModelQueryService service = new ModelQueryServiceImpl(auth, config);

    @BeforeEach
    void stub() {
        when(auth.authenticate(any())).thenReturn(null);
        Route route = new Route();
        route.setId(1L);
        route.setAlias("glm-4-flash");
        route.setStatus(1);
        RouteView view = new RouteView(route, List.of());
        when(config.snapshot()).thenReturn(new ConfigSnapshot(
                Map.of(), Map.of(), Map.of("glm-4-flash", view), Map.of(1L, view), Map.of(), Map.of(), List.of(view)));
    }

    @Test
    void listModels_shouldExposeCreatedAsEpochSeconds() {
        long before = System.currentTimeMillis() / 1000 - 5;
        JSONObject model = service.listModels(new DataPlaneAuthCmd("Bearer sk-llm-x", "127.0.0.1", null, "/v1/models"))
                .getJSONArray("data").getJSONObject(0);
        assertEquals("model", model.getString("object"));
        assertEquals("zone-llm-gateway", model.getString("owned_by"));
        long created = model.getLongValue("created");
        assertTrue(created >= before && created <= System.currentTimeMillis() / 1000);
    }

    @Test
    void modelDetail_shouldExposeCreated() {
        JSONObject model = service.modelDetail(new DataPlaneAuthCmd("Bearer sk-llm-x", "127.0.0.1", "glm-4-flash", "/v1/models/x"));
        assertTrue(model.getLongValue("created") > 0);
    }
}

class StatsServiceTest {

    @Test
    void byChannel_shouldExcludeRowsWithoutChannel() {
        UsageStatRepository repo = mock(UsageStatRepository.class);
        when(repo.listByDateRange(any(), any())).thenReturn(List.of(
                statDay(1L, 4, 4), statDay(0L, 2, 0)));
        StatsService stats = new StatsServiceImpl(repo, mock(QuotaUsageRepository.class), mock(AppRepository.class));
        List<GroupRowRes> rows = stats.byChannel(new RangeReq());
        assertEquals(1, rows.size());
        assertEquals(4, rows.get(0).requests());
    }

    private static UsageStatDay statDay(long channelId, int requests, int success) {
        UsageStatDay row = new UsageStatDay();
        row.setStatDate(LocalDate.now());
        row.setAppId(1L);
        row.setAlias("a");
        row.setChannelId(channelId);
        row.setRequestCount(requests);
        row.setSuccessCount(success);
        row.setLatencyAvgMs(10);
        return row;
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='ModelQueryServiceTest,StatsServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: `listModels_shouldExposeCreatedAsEpochSeconds` 与 `modelDetail_shouldExposeCreated` 失败（`created` 为 0）；`byChannel_shouldExcludeRowsWithoutChannel` 失败（返回 2 行）。

- [ ] **Step 3: Implement**
  - `ModelQueryServiceImpl`：新增实例字段记启动时间的 Unix 秒，在构造时赋值；`modelEntry` 增加 `created`。
  - `StatsServiceImpl`：`byChannel` 的分组键在渠道为 null 或 0 时取 null，由既有过滤条件排除。

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='ModelQueryServiceTest,StatsServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: `Tests run: 3, Failures: 0, Errors: 0`

- [ ] **Step 5: Commit**

```bash
git add server/zone-llm-gateway-service
git commit -m "feat(service): 模型清单补 created，按渠道统计排除无渠道行"
```

---

### Task 9: 总览页修正

**Files:**
- Modify: `web/src/pages/Dashboard.tsx:8`（`Monitor` 接口）
- Modify: `web/src/pages/Dashboard.tsx:83`（写死的 `+12.4%`）
- Modify: `web/src/pages/Dashboard.tsx:86`（并发数）
- Test: `web/src/pages/Dashboard.test.tsx`

**Interfaces:**
- Consumes: `POST /stats/trend` 返回按日期升序的 `{date, requests, tokens, cost, errors}` 数组；`POST /monitor/snapshot` 返回的 `activeConcurrency`、`activeStreams`。
- Produces: `export function tokenTrendBadge(trend: TrendRow[]): string | null`。不足两行或昨日 token 小于等于 0 时返回 null；否则返回带正负号、保留一位小数的百分比，如 `+50.0%`、`-12.3%`；持平返回 `0.0%`。

- [ ] **Step 1: Write the failing test**

```tsx
vi.mock('../api/client', () => ({ default: vi.fn() }));
vi.mock('echarts-for-react', () => ({ default: () => <div data-testid="trend-chart" /> }));
import api from '../api/client';
import Dashboard, { tokenTrendBadge } from './Dashboard';
import type { Mock } from 'vitest';

function mockApi(yesterdayTokens: number) {
  (api as Mock).mockImplementation((_m: string, path: string) => {
    if (path === '/stats/overview') return Promise.resolve({ requests: 12, success: 10, tokens: 150, cost: 0.5 });
    if (path === '/monitor/snapshot') {
      return Promise.resolve({ qpsRecent1m: 3, requests5m: 9, errorRate5m: 0.1, activeStreams: 2, activeConcurrency: 7, meterDropped: 0, channels: [] });
    }
    if (path === '/stats/trend') {
      return Promise.resolve([
        { date: '2026-12-12', requests: 5, tokens: yesterdayTokens, cost: 0, errors: 0 },
        { date: '2026-12-13', requests: 12, tokens: 150, cost: 0, errors: 2 },
      ]);
    }
    return Promise.resolve({});
  });
}

describe('tokenTrendBadge', () => {
  it('computes day-over-day change from the last two rows', () => {
    expect(tokenTrendBadge([{ tokens: 100 }, { tokens: 150 }] as never)).toBe('+50.0%');
    expect(tokenTrendBadge([{ tokens: 200 }, { tokens: 150 }] as never)).toBe('-25.0%');
  });
  it('returns null without a usable baseline', () => {
    expect(tokenTrendBadge([] as never)).toBeNull();
    expect(tokenTrendBadge([{ tokens: 0 }, { tokens: 150 }] as never)).toBeNull();
  });
});

describe('Dashboard KPI line', () => {
  it('shows real concurrency and the computed trend', async () => {
    mockApi(100);
    const { container } = render(<Dashboard />);
    expect(await screen.findByText('+50.0%')).toBeInTheDocument();
    expect(screen.getByText((_t, el) => el?.tagName === 'SPAN' && /并发\s*7\s*·\s*SSE\s*2/.test(el.textContent ?? ''))).toBeInTheDocument();
    expect(container.textContent).not.toContain('+12.4%');
  });

  it('hides the trend badge when yesterday has no tokens', async () => {
    mockApi(0);
    render(<Dashboard />);
    await waitFor(() => expect((api as Mock).mock.calls.length).toBeGreaterThanOrEqual(3));
    expect(screen.queryByText(/[+-]\d+\.\d%/)).toBeNull();
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd web && pnpm vitest run src/pages/Dashboard.test.tsx`
Expected: 失败，`tokenTrendBadge` 未导出，且页面仍显示 `+12.4%`。

- [ ] **Step 3: Implement**
  - `Monitor` 接口补 `activeConcurrency: number`。
  - `tokenTrendBadge` 实现上述规则；「今日 tokens」卡片的角标改为调用它。
  - KpiCard 的 `trend` 属性允许 null，为 null 时不渲染角标节点。
  - 实时卡片的文案改为「并发 {activeConcurrency} · SSE {activeStreams} · 丢弃 {meterDropped}」。

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd web && pnpm vitest run src/pages/Dashboard.test.tsx`
Expected: `Tests  4 passed (4)`

- [ ] **Step 5: Commit**

```bash
git add web/src/pages/Dashboard.tsx web/src/pages/Dashboard.test.tsx
git commit -m "fix(web): 总览页趋势角标改为真实环比，并发数读正确字段"
```

---

### Task 10: 集成测试、端到端脚本、运行时实证与台账

**Files:**
- Modify: `T:bootstrap/integration/DataPlaneIntegrationTest.java`
- Modify: `scripts/e2e.sh`（步骤 3 之后）
- Modify: `AGENTS.md`（项目速览的备注末尾追加本批登记）
- Modify: `docs/superpowers/specs/2026-12-13-data-plane-failure-visibility-design.md`（状态改为已交付）

**Interfaces:**
- Consumes: 既有集成测试助手 `post(path, body, bearer)`、`accessLine(traceId)`、`setApp(sql)`、`chatBody(alias, stream)`、`key`；脚本里既有的 `$BASE`、`$KEY`。
- Produces: 无代码接口。

- [ ] **Step 1: Add and adjust integration tests**

`DataPlaneIntegrationTest` 新增一个 JDBC 查询助手 `queryRow(sql)`，返回结果集第一行的 `JSONObject`，连接参数与 `setApp` 相同。

修改既有用例：

- `invalidKey_shouldReturn401OpenAiErrorBody`（`@Order(2)`）：取响应体 `error.trace_id`，断言 6 秒内有访问行，且 `code` 为 `"401"`、`gwCode` 为 `"invalid_api_key"`、`getLong("appId")` 为 null。
- `qpmLimit_shouldReturn429`（`@Order(6)`）：第三个非流式请求得到 429 后，取其响应体 `error.trace_id`，断言 6 秒内有访问行且 `code` 为 `"429"`、`gwCode` 为 `"rate_limit_exceeded"`、`appId` 为 1；紧接着再发一个流式请求，断言状态 429、Content-Type 以 `application/json` 开头、`error.code` 为 `rate_limit_exceeded`。原有的恢复配额与等待不变。
- `models_shouldOnlyExposeEnabledAliases`（`@Order(3)`）：断言 `data[0].created` 大于 0。
- `stream_shouldEmitUsageAndDone`（`@Order(4)`）：断言响应头 `X-Gw-Trace-Id` 存在。

新增用例（顺序号 1–7、90、91 已被既有用例占用，所以从 8 开始）：

```java
@Test
@Order(8)
void stream_invalidKey_shouldReturn401JsonNotEventStream() throws Exception {
    HttpResponse<String> resp = post("/v1/chat/completions", chatBody("test-alias", true), "sk-llm-" + "0".repeat(32));
    assertEquals(401, resp.statusCode(), resp.body());
    assertTrue(resp.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
    assertFalse(resp.body().contains("data:"));
    assertEquals("invalid_api_key", JSON.parseObject(resp.body()).getJSONObject("error").getString("code"));
}
```

其余新增用例的顺序号与断言：

| 顺序 | 用例名 | 前置 | 断言 |
|---|---|---|---|
| 9 | `stream_quotaExceeded_shouldReturn403Json` | `daily_token_quota = 5`，等 5.1 秒 | 流式请求状态 403；Content-Type 以 `application/json` 开头；`error.code` 为 `quota_exceeded`；finally 恢复配额并再等 5.1 秒 |
| 10 | `allChannelsFailed_shouldReturn502AndEmitFailureLine` | 插入路由 3 `fail-alias`，唯一候选为渠道 1 与模型 1，等 5.5 秒 | 状态 502；`error.code` 为 `all_channels_failed`；访问行 `code` 为 `"502"`、`gwCode` 为 `"all_channels_failed"`、`attempts` 含 `mock-a` 与 `http_500`、`alias` 为 `fail-alias`、`appId` 为 1；轮询 6 秒，`gw_usage_stat_day` 中 `app_id = 1 AND alias = 'fail-alias' AND channel_id = 0` 的行 `request_count >= 1` 且 `success_count = 0`；finally 删除该路由的候选与路由 |
| 11 | `stream_clientDisconnect_shouldReleaseAndRecordClientAborted` | 先把应用 `concurrency_limit` 改为 1，等 5.1 秒；再插入慢速 mock 渠道 3（`extra` 为 `{"chunkIntervalMs":200,"totalTokens":60,"failRate":0.0}`、`credential_mode` 为 `NONE`）、模型 3、路由 4 `slow-alias` 及其候选，等 5.5 秒 | 用 `BodyHandlers.ofInputStream` 向 `slow-alias` 发流式请求，状态 200；响应头 `X-Gw-Trace-Id` 存在；从响应体读到前若干字节后关闭流；等 2 秒；随后一条 `test-alias` 的非流式请求返回 200（并发槽已归还，未归还时是 429）；按 `traceId` 取到的访问行 `code` 为 `"499"`、`gwCode` 为 `client_aborted`；finally 删除候选、路由、模型、渠道，恢复 `concurrency_limit = 50`，并等 5.1 秒 |
| 12 | `modelNotFound_shouldReturn404AndEmitFailureLine` | 无（此时应用默认路由为空） | 向 `unknown-model` 发非流式请求，状态 404；`error.code` 为 `model_not_found`；访问行 `code` 为 `"404"`、`gwCode` 为 `model_not_found`、`alias` 为 `unknown-model`、`appId` 为 1 |

说明：

- 渠道 1 的注入是 `failRate 1.0, failCode 500`，所以第 10 条的唯一候选必失败。
- 新增的渠道、模型、路由要等配置快照 5 秒过期后才进快照，所以第 10、11 条在造数之后各等 5.5 秒。
- 第 11 条里 JDK 的 `HttpClient` 在响应体流被提前关闭时会断开连接；网关在写出下一帧时探测到断开。慢速渠道每 200 毫秒一帧，2 秒足够探测到。

- [ ] **Step 2: Run the integration test class**

Run: `cd server && mvn -q -pl zone-llm-gateway-bootstrap -am test -Dtest='DataPlaneIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 全部通过，含原有 9 条。

- [ ] **Step 3: Add the e2e step and do the runtime checks**

先按项目 `AGENTS.md` 的要求读工作区总纲第二至六节。本批不改端口、密钥、中间件，不需要改登记。

在 `scripts/e2e.sh` 步骤 3 之后新增步骤 3.5：

```bash
echo "== 3.5 流式错误语义（无效密钥应 401 JSON；有效流式应带 X-Gw-Trace-Id）=="
S401=$(curl -s -o /tmp/gw-e2e-s401.txt -w '%{http_code} %{content_type}' --max-time 15 "$BASE/v1/chat/completions" \
  -H "Authorization: Bearer sk-llm-00000000000000000000000000000000" -H 'Content-Type: application/json' \
  -d '{"model":"glm-4-flash","messages":[{"role":"user","content":"hi"}],"max_tokens":8,"stream":true}')
echo "$S401" | grep -q '^401 application/json' || { echo "流式无效密钥应 401 JSON，实际: $S401"; cat /tmp/gw-e2e-s401.txt; exit 1; }
curl -s -N -D /tmp/gw-e2e-sh.txt --max-time 60 "$BASE/v1/chat/completions" \
  -H "Authorization: Bearer $KEY" -H 'Content-Type: application/json' \
  -d '{"model":"glm-4-flash","messages":[{"role":"user","content":"数到 3"}],"max_tokens":12,"stream":true}' > /dev/null
grep -qi "x-gw-trace-id" /tmp/gw-e2e-sh.txt || { echo "流式响应头缺 X-Gw-Trace-Id"; exit 1; }
echo "流式错误语义 OK：无效密钥 401 JSON，有效流式带 X-Gw-Trace-Id"
```

重启网关（`bash scripts/start.sh`，后台运行，日志落 `logs/bootstrap-nohup.log`），然后逐条用 curl 实证并记录结果：

| 调用 | 预期 |
|---|---|
| 无效密钥，`stream=true` | 401，响应体是 `invalid_api_key` 的 JSON |
| 无效密钥，`stream=false` | 401，JSON（原有行为不变） |
| 有效密钥，`stream=true` | 200，响应头含 `X-Gw-Trace-Id`，帧以 `data: [DONE]` 结尾 |
| 有效密钥，流式请求在首帧后 1 秒用 `curl --max-time 1` 断开，连续 3 次，再查监控快照 | `activeConcurrency` 在 3 秒内回到断开前的值 |
| 取一个 401 响应体里的 `trace_id`，按步骤 5 的方式在平台 ClickHouse 查 `zlog.common_log` | 30 秒内查到该行，`code` 为 401，`gwCode` 为 `invalid_api_key` |

监控快照用脚本步骤 1 的 `signed_admin` 助手调 `POST /api/admin/v1/monitor/snapshot`。

- [ ] **Step 4: Run the full suites and the e2e script**

Run: `cd server && mvn -q clean test`
Expected: `BUILD SUCCESS`，ArchUnit 七条与全部集成用例通过，无失败与错误。

Run: `cd web && pnpm test && pnpm build`
Expected: 全部前端测试通过；`tsc -b && vite build` 无错误。

Run: `bash scripts/e2e.sh`
Expected: 原有各步骤与新增的步骤 3.5 全部通过。

浏览器打开总览页，确认：今日 tokens 的角标是算出来的环比或没有角标；实时卡片里并发与 SSE 是两个不同的数。

- [ ] **Step 5: Update the ledgers and commit**

- `AGENTS.md`：在项目速览的备注末尾追加本批登记，写明改动点、测试数量、验证结果，以及「无端口、密钥、中间件变动」。
- 设计稿的状态改为「已交付」。
- 提交：

```bash
git add -A
git commit -m "feat: 批 0 数据面失败可见性与流式错误语义"
```
