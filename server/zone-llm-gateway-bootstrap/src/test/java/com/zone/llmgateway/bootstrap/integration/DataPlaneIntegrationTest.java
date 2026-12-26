package com.zone.llmgateway.bootstrap.integration;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.bootstrap.GatewayApplication;
import com.zone.llmgateway.common.util.ApiKeyManager;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.connection.RedisConnection;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 数据面全链路集成测试（task 5.4）：鉴权→限流→配额→路由→容灾注入→落库。
 * 使用独立库 zone_llm_gateway_test 与 Redis db5，不污染开发数据；两者可用 -Dgw.it.db-name / -Dgw.it.redis-db 改指它处；
 * 全部上游走 mock 渠道（零真实额度），覆盖 data-plane / llm-routing / usage-governance 规格 Scenario。
 */
@SpringBootTest(classes = GatewayApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=jdbc:mysql://localhost:3306/${gw.it.db-name:zone_llm_gateway_test}?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true",
                "spring.datasource.username=root",
                "spring.datasource.password=rootroot",
                "spring.data.redis.database=${gw.it.redis-db:5}",
                "spring.flyway.enabled=false",
                "spring.threads.virtual.enabled=false",
                "llm-gateway.metering.estimate-fallback=true",
        })
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DataPlaneIntegrationTest {

    /**
     * 集成测试独占的外部资源（MySQL 库名 / Redis 库序号），缺省为登记在册的测试库。
     * 多个检出并行跑测试时用 -Dgw.it.db-name / -Dgw.it.redis-db 错开，避免互相建删库、互踩计数与拉黑。
     */
    private static final String IT_DB = System.getProperty("gw.it.db-name", "zone_llm_gateway_test");
    /** 与 IT_DB 同一隔离机制：-Dgw.it.redis-db 覆盖（缺省 db5）。 */
    private static final int IT_REDIS_DB = Integer.getInteger("gw.it.redis-db", 5);

    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final String TEST_DB_URL = "jdbc:mysql://localhost:3306/" + IT_DB + "?useSSL=false&allowPublicKeyRetrieval=true";
    private static String key;
    @LocalServerPort
    private int port;

    /**
     * 须静态：GatewayStartupRunner 在上下文装载期即访问 MySQL（PER_CLASS 实例先建、上下文早于非静态
     * @BeforeAll——库未建即 Unknown database；批 1 任务 5 同款裁决）。Redis flush 因此手建连接（suite 集成测试同款）。
     */
    @BeforeAll
    static void prepareDatabase() throws Exception {
        try (Connection conn = DriverManager.getConnection(
                "jdbc:mysql://localhost:3306/?useSSL=false&allowPublicKeyRetrieval=true", "root", "rootroot");
             Statement st = conn.createStatement()) {
            st.execute("DROP DATABASE IF EXISTS " + IT_DB);
            st.execute("CREATE DATABASE " + IT_DB + " DEFAULT CHARACTER SET utf8mb4");
            st.execute("USE " + IT_DB);
            for (String sql : splitStatements(loadSchema())) {
                st.execute(sql);
            }
        }
        // Redis 测试库同样从干净状态开始：上一轮留下的拉黑（健康窗口触发的 60s 拉黑）与计数会让下一轮的路由/限流断言失真
        RedisStandaloneConfiguration redisCfg = new RedisStandaloneConfiguration("127.0.0.1", 6379);
        redisCfg.setDatabase(IT_REDIS_DB);
        LettuceConnectionFactory redisFactory = new LettuceConnectionFactory(redisCfg);
        redisFactory.afterPropertiesSet();
        try (RedisConnection conn = redisFactory.getConnection()) {
            conn.serverCommands().flushDb();
        } finally {
            redisFactory.destroy();
        }
        seed();
    }

    @AfterAll
    static void cleanup() throws Exception {
        try (Connection conn = DriverManager.getConnection(
                "jdbc:mysql://localhost:3306/?useSSL=false&allowPublicKeyRetrieval=true", "root", "rootroot");
             Statement st = conn.createStatement()) {
            st.execute("DROP DATABASE IF EXISTS " + IT_DB);
        }
    }

    private static String loadSchema() throws Exception {
        // V1 建表 + V2 日志退役 + V3 身份与权限（批 2）：三段拼后统一重定向到测试库
        StringBuilder sb = new StringBuilder();
        for (String name : new String[]{"V1__init_schema.sql", "V2__migrate_logging_to_platform.sql",
                "V3__identity_and_permission.sql", "V4__usage_governance.sql", "V5__approval_workflow.sql",
                    "V6__operation_audit.sql"}) {
            try (var in = DataPlaneIntegrationTest.class.getResourceAsStream("/db/migration/" + name)) {
                if (in == null)
                    throw new IllegalStateException(name + " 不在 classpath（bootstrap resources db/migration）");
                sb.append(new String(in.readAllBytes(), StandardCharsets.UTF_8)).append("\n");
            }
        }
        return sb.toString();
    }

    private static List<String> splitStatements(String big) {
        // schema.sql 面向开发库 zone_llm_gateway；测试统一重定向到自己的测试库
        String redirected = big.replace("zone_llm_gateway", IT_DB);
        List<String> out = new ArrayList<>();
        for (String raw : redirected.split(";")) {
            String s = raw.replaceAll("--.*", "").trim();
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }

    /**
     * 测试种子：2 个 mock 渠道（A=500 注入 / B=正常）、别名 test-alias、应用 itest、密钥、QPM/配额由用例调整
     */
    private static void seed() throws Exception {
        try (Connection conn = DriverManager.getConnection(
                "jdbc:mysql://localhost:3306/" + IT_DB + "?useSSL=false&allowPublicKeyRetrieval=true", "root", "rootroot");
             Statement st = conn.createStatement()) {
            st.execute("INSERT INTO gw_app (id, app_code, name, status, qpm_limit, concurrency_limit, daily_token_quota, monthly_token_quota, remark) " +
                    "VALUES (1, 'itest', '集成测试', 1, 1000, 50, 100000000, 0, 'integration test')");
            // 厂商主数据：渠道 provider 引用，缺失则渠道视同待配置
            st.execute("INSERT INTO gw_provider (id, code, display_name, adapter, base_url, env_key, status) VALUES " +
                    "(1, 'mock', 'Mock 模拟', 'mock', NULL, NULL, 1)");
            st.execute("INSERT INTO gw_channel (id, code, name, provider, base_url, timeout_ms, credential_mode, status, extra) VALUES " +
                    "(1, 'mock-a', 'MockA', 'mock', NULL, 60000, 'NONE', 1, '{\"chunkIntervalMs\":1,\"totalTokens\":20,\"failRate\":1.0,\"failCode\":500}'), " +
                    "(2, 'mock-b', 'MockB', 'mock', NULL, 60000, 'NONE', 1, '{\"chunkIntervalMs\":1,\"totalTokens\":30,\"failRate\":0.0}')");
            st.execute("INSERT INTO gw_model (id, channel_id, model_name, capability, price_in, price_out, status) VALUES " +
                    "(1, 1, 'mock-chat-a', 'chat', 0, 0, 1), (2, 2, 'mock-chat-b', 'chat', 0, 0, 1)");
            st.execute("INSERT INTO gw_route (id, alias, max_failover, status) VALUES (1, 'test-alias', 3, 1)");
            st.execute("INSERT INTO gw_route_target (route_id, channel_id, model_id, priority, weight, degraded, enabled) VALUES " +
                    "(1, 1, 1, 100, 100, 0, 1), (1, 2, 2, 200, 100, 1, 1)");
        }
        // 密钥：盐化哈希入库，明文供测试使用
        key = ApiKeyManager.generate();
        String salt = ApiKeyManager.newSalt();
        try (Connection conn = DriverManager.getConnection(
                "jdbc:mysql://localhost:3306/" + IT_DB + "?useSSL=false&allowPublicKeyRetrieval=true", "root", "rootroot");
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO gw_api_key (app_id, name, key_prefix, salt, key_hash, status, created_at) VALUES (1, 'it', ?, ?, ?, 1, NOW())")) {
            ps.setString(1, key.substring(0, 12) + key.substring(key.length() - 4));
            ps.setString(2, salt);
            ps.setString(3, ApiKeyManager.hash(salt, key));
            ps.executeUpdate();
        }
    }

    private HttpResponse<String> post(String path, JSONObject body, String bearer) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json");
        if (bearer != null) {
            b.header("Authorization", "Bearer " + bearer);
        }
        return HTTP.send(b.POST(HttpRequest.BodyPublishers.ofString(body.toJSONString())).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private JSONObject chatBody(String alias, boolean stream) {
        return new JSONObject()
                .fluentPut("model", alias)
                .fluentPut("messages", new JSONArray().fluentAdd(new JSONObject()
                        .fluentPut("role", "user").fluentPut("content", "hi")))
                .fluentPut("stream", stream)
                .fluentPut("max_tokens", 8);
    }

    @Test
    @Order(1)
    void fullChain_shouldFailoverFromMockAtoMockB() throws Exception {
        HttpResponse<String> resp = post("/v1/chat/completions", chatBody("test-alias", false), key);
        assertEquals(200, resp.statusCode(), resp.body());
        assertTrue(resp.headers().firstValue("X-Gw-Trace-Id").isPresent());
        assertEquals("mock-b", resp.headers().firstValue("X-Gw-Channel").orElse(""),
                "主候选注入 500 应切换至 mock-b");
        assertEquals("1", resp.headers().firstValue("X-Gw-Retried").orElse(""));
        JSONObject body = JSON.parseObject(resp.body());
        assertNotNull(body.getJSONObject("usage"));
        assertTrue(body.getJSONObject("usage").getIntValue("total_tokens") > 0);
    }

    @Test
    @Order(2)
    void invalidKey_shouldReturn401OpenAiErrorBody() throws Exception {
        HttpResponse<String> resp = post("/v1/chat/completions", chatBody("test-alias", false), "sk-llm-" + "0".repeat(32));
        assertEquals(401, resp.statusCode());
        JSONObject err = JSON.parseObject(resp.body()).getJSONObject("error");
        assertEquals("invalid_api_key", err.getString("code"));
        assertNotNull(err.getString("trace_id"));
        // 无密钥同语义（防枚举）
        HttpResponse<String> none = post("/v1/chat/completions", chatBody("test-alias", false), null);
        assertEquals(401, none.statusCode());
        assertEquals("invalid_api_key", JSON.parseObject(none.body()).getJSONObject("error").getString("code"));
        // 鉴权失败同样有访问行：没有应用，带状态码与错误码
        String traceId = err.getString("trace_id");
        JSONObject row = JSON.parseObject(accessLine(traceId));
        assertNotNull(row, "6s 内应发射鉴权失败访问行 traceId=" + traceId);
        assertFailureLine(row, "401", "invalid_api_key");
        assertNull(row.getLong("appId"), "鉴权失败没有应用");
    }

    @Test
    @Order(3)
    void models_shouldOnlyExposeEnabledAliases() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v1/models"))
                .header("Authorization", "Bearer " + key).GET().build();
        HttpResponse<String> get = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, get.statusCode());
        JSONArray data = JSON.parseObject(get.body()).getJSONArray("data");
        assertEquals(1, data.size());
        assertEquals("test-alias", data.getJSONObject(0).getString("id"));
        assertTrue(data.getJSONObject(0).getLongValue("created") > 0, "OpenAI 模型对象必填 created");
    }

    @Test
    @Order(4)
    void stream_shouldEmitUsageAndDone() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v1/chat/completions"))
                .header("Authorization", "Bearer " + key)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(chatBody("test-alias", true).toJSONString()))
                .build();
        HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode());
        assertTrue(resp.headers().firstValue("X-Gw-Trace-Id").isPresent(), "流式响应头应带 X-Gw-Trace-Id");
        String body = resp.body();
        assertTrue(body.contains("data: [DONE]"), "应有终止帧");
        assertTrue(body.contains("\"usage\""), "应有 usage 帧（mock 末帧携带）");
        assertTrue(body.contains("data: "), "SSE 帧格式 data: 前缀");
    }

    @Test
    @Order(5)
    void quotaExceeded_shouldReturn403ThenRecover() throws Exception {
        setApp("UPDATE gw_app SET daily_token_quota = 5 WHERE id = 1");
        Thread.sleep(5100); // 等待配置缓存过期（5s TTL）
        HttpResponse<String> resp = post("/v1/chat/completions", chatBody("test-alias", false), key);
        assertEquals(403, resp.statusCode());
        assertEquals("quota_exceeded", JSON.parseObject(resp.body()).getJSONObject("error").getString("code"));
        setApp("UPDATE gw_app SET daily_token_quota = 100000000 WHERE id = 1");
        Thread.sleep(5100);
        HttpResponse<String> ok = post("/v1/chat/completions", chatBody("test-alias", false), key);
        assertEquals(200, ok.statusCode(), "提升配额后即时恢复");
    }

    @Test
    @Order(6)
    void qpmLimit_shouldReturn429() throws Exception {
        setApp("UPDATE gw_app SET qpm_limit = 2 WHERE id = 1");
        try {
            Thread.sleep(5100);
            waitUntilMinuteHead();
            HttpResponse<String> third = null;
            for (int i = 0; i < 3; i++) {
                third = post("/v1/chat/completions", chatBody("test-alias", false), key);
            }
            assertEquals(429, third.statusCode(), "QPM=2 第 3 个请求应 429");
            // 限流失败有访问行（已认证，带应用）
            String traceId = JSON.parseObject(third.body()).getJSONObject("error").getString("trace_id");
            JSONObject row = JSON.parseObject(accessLine(traceId));
            assertNotNull(row, "6s 内应发射限流失败访问行 traceId=" + traceId);
            assertFailureLine(row, "429", "rate_limit_exceeded");
            assertEquals(1, row.getIntValue("appId"));
            // 流式请求首帧前被限流：以状态码 + JSON 错误体返回，而不是 200 事件流
            assertJsonError(post("/v1/chat/completions", chatBody("test-alias", true), key), 429, "rate_limit_exceeded");
            // 手写客户端常带 Accept: text/event-stream：错误体不应因内容协商被吞掉
            HttpRequest sse = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v1/chat/completions"))
                    .header("Authorization", "Bearer " + key)
                    .header("Content-Type", "application/json")
                    .header("Accept", "text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString(chatBody("test-alias", true).toJSONString()))
                    .build();
            assertJsonError(HTTP.send(sse, HttpResponse.BodyHandlers.ofString()), 429, "rate_limit_exceeded");
        } finally {
            // 用例中途失败也要恢复，否则后续用例全部被限流
            setApp("UPDATE gw_app SET qpm_limit = 1000 WHERE id = 1");
            Thread.sleep(5100);
        }
    }

    // ===== route-app-binding：三层解析集成场景（独立路由/绑定数据，跑在既有种子之上） =====

    @Test
    @Order(7)
    void requestLog_shouldRecordFullChain() throws Exception {
        // gw_request_log 落库退役 → access JSON 行发射（通用 common_log 十字段契约）
        // 断言发射文件行（surefire 工作目录 = 模块目录，Vector glob 之外，故断言文件而非平台 CH）
        HttpResponse<String> resp = post("/v1/chat/completions", chatBody("test-alias", false), key);
        assertEquals(200, resp.statusCode(), resp.body());
        String traceId = resp.headers().firstValue("X-Gw-Trace-Id").orElseThrow();
        String line = accessLine(traceId);
        assertNotNull(line, "6s 内应发射 access 行 traceId=" + traceId);
        JSONObject row = JSON.parseObject(line);
        assertEquals("/v1/chat/completions", row.getString("path"));
        assertEquals("POST", row.getString("method"));
        assertEquals("OK", row.getString("msg"));
        assertEquals(1, row.getIntValue("appId"));
        assertEquals("test-alias", row.getString("alias"));
        assertEquals(2, row.getIntValue("channelId"), "最终渠道为 mock-b");
        assertEquals("200", row.getString("code"));
        assertTrue(row.getIntValue("totalTokens") > 0);
        assertTrue(row.getString("attempts").contains("mock-b"), "attempts 应含成功跳: " + row.getString("attempts"));
        assertTrue(row.getIntValue("retried") >= 0);
        assertTrue(row.getString("summary") != null);
    }

    // ===== 失败可见性与流式错误语义（批 0）：首帧前失败按状态码返回 JSON；每次失败都有访问行 =====

    @Test
    @Order(8)
    void stream_invalidKey_shouldReturn401JsonNotEventStream() throws Exception {
        HttpResponse<String> resp = post("/v1/chat/completions", chatBody("test-alias", true), "sk-llm-" + "0".repeat(32));
        assertJsonError(resp, 401, "invalid_api_key");
        assertFalse(resp.body().contains("data:"), "首帧前失败不应有事件流帧");
    }

    @Test
    @Order(9)
    void stream_quotaExceeded_shouldReturn403Json() throws Exception {
        setApp("UPDATE gw_app SET daily_token_quota = 5 WHERE id = 1");
        try {
            Thread.sleep(5100); // 等待配置缓存过期（5s TTL）
            assertJsonError(post("/v1/chat/completions", chatBody("test-alias", true), key), 403, "quota_exceeded");
        } finally {
            setApp("UPDATE gw_app SET daily_token_quota = 100000000 WHERE id = 1");
            Thread.sleep(5100);
        }
    }

    @Test
    @Order(10)
    void allChannelsFailed_shouldReturn502AndEmitFailureLine() throws Exception {
        // 唯一候选为 mock-a（注入 500），必穷尽
        setApp("INSERT INTO gw_route (id, alias, max_failover, status) VALUES (3, 'fail-alias', 3, 1)");
        setApp("INSERT INTO gw_route_target (route_id, channel_id, model_id, priority, weight, degraded, enabled) VALUES (3, 1, 1, 100, 100, 0, 1)");
        try {
            Thread.sleep(5500); // 等配置快照 5s TTL 刷新，新路由进入快照
            HttpResponse<String> resp = post("/v1/chat/completions", chatBody("fail-alias", false), key);
            assertEquals(502, resp.statusCode(), resp.body());
            JSONObject err = JSON.parseObject(resp.body()).getJSONObject("error");
            assertEquals("all_channels_failed", err.getString("code"));
            String traceId = err.getString("trace_id");
            JSONObject row = JSON.parseObject(accessLine(traceId));
            assertNotNull(row, "6s 内应发射容灾穷尽失败访问行 traceId=" + traceId);
            assertFailureLine(row, "502", "all_channels_failed");
            assertEquals("fail-alias", row.getString("alias"));
            assertEquals(1, row.getIntValue("appId"));
            assertTrue(row.getString("attempts").contains("mock-a") && row.getString("attempts").contains("http_500"),
                    "attempts 应含每跳结果: " + row.getString("attempts"));
            // 认证后的失败计入统计：没有渠道记 0，计一次请求、不计成功
            JSONObject stat = awaitRow("SELECT request_count, success_count FROM gw_usage_stat_day "
                    + "WHERE app_id = 1 AND alias = 'fail-alias' AND channel_id = 0");
            assertNotNull(stat, "6s 内应累加统计行 alias=fail-alias");
            assertTrue(stat.getLongValue("request_count") >= 1, String.valueOf(stat));
            assertEquals(0, stat.getLongValue("success_count"), String.valueOf(stat));
        } finally {
            setApp("DELETE FROM gw_route_target WHERE route_id = 3");
            setApp("DELETE FROM gw_route WHERE id = 3");
        }
    }

    @Test
    @Order(11)
    void stream_clientDisconnect_shouldReleaseAndRecordClientAborted() throws Exception {
        // 应用并发上限设为 1：流中断开后若不归还并发槽，后续请求会被 429 拒绝
        setApp("UPDATE gw_app SET concurrency_limit = 1 WHERE id = 1");
        setApp("INSERT INTO gw_channel (id, code, name, provider, base_url, timeout_ms, credential_mode, status, extra) VALUES "
                + "(3, 'mock-slow', 'MockSlow', 'mock', NULL, 60000, 'NONE', 1, '{\"chunkIntervalMs\":200,\"totalTokens\":60,\"failRate\":0.0}')");
        setApp("INSERT INTO gw_model (id, channel_id, model_name, capability, price_in, price_out, status) VALUES "
                + "(3, 3, 'mock-chat-slow', 'chat', 0, 0, 1)");
        setApp("INSERT INTO gw_route (id, alias, max_failover, status) VALUES (4, 'slow-alias', 3, 1)");
        setApp("INSERT INTO gw_route_target (route_id, channel_id, model_id, priority, weight, degraded, enabled) VALUES (4, 3, 3, 100, 100, 0, 1)");
        try {
            Thread.sleep(5500); // 等配置快照 5s TTL 刷新
            HttpRequest req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v1/chat/completions"))
                    .header("Authorization", "Bearer " + key)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(chatBody("slow-alias", true).toJSONString()))
                    .build();
            HttpResponse<InputStream> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
            assertEquals(200, resp.statusCode());
            String traceId = resp.headers().firstValue("X-Gw-Trace-Id").orElseThrow();
            try (InputStream body = resp.body()) {
                assertTrue(readFirstByte(body) >= 0, "应收到首帧的首字节");
            } // 读完首字节即关闭响应体 = 客户端在首帧后断开
            Thread.sleep(2000); // 慢速渠道每 200ms 一帧：下一帧写出时探测到断开，归还并发槽
            HttpResponse<String> next = post("/v1/chat/completions", chatBody("test-alias", false), key);
            assertEquals(200, next.statusCode(), "并发上限=1：流断开后应归还并发槽（未归还是 429）: " + next.body());
            JSONObject row = JSON.parseObject(accessLine(traceId));
            assertNotNull(row, "6s 内应发射访问行 traceId=" + traceId);
            assertFailureLine(row, "499", "client_aborted");
        } finally {
            setApp("DELETE FROM gw_route_target WHERE route_id = 4");
            setApp("DELETE FROM gw_route WHERE id = 4");
            setApp("DELETE FROM gw_model WHERE id = 3");
            setApp("DELETE FROM gw_channel WHERE id = 3");
            setApp("UPDATE gw_app SET concurrency_limit = 50 WHERE id = 1");
            Thread.sleep(5100);
        }
    }

    @Test
    @Order(12)
    void modelNotFound_shouldReturn404AndEmitFailureLine() throws Exception {
        // 此时应用默认路由为空（Order 90 才设置）：未知别名 → model_not_found
        HttpResponse<String> resp = post("/v1/chat/completions", chatBody("unknown-model", false), key);
        assertEquals(404, resp.statusCode(), resp.body());
        JSONObject err = JSON.parseObject(resp.body()).getJSONObject("error");
        assertEquals("model_not_found", err.getString("code"));
        JSONObject row = JSON.parseObject(accessLine(err.getString("trace_id")));
        assertNotNull(row, "6s 内应发射访问行 traceId=" + err.getString("trace_id"));
        assertFailureLine(row, "404", "model_not_found");
        assertEquals("unknown-model", row.getString("alias"));
        assertEquals(1, row.getIntValue("appId"));
    }

    @Test
    @Order(90)
    void routeBinding_globalMiss_fallsBackToAppDefaultRoute() throws Exception {
        // 应用默认链=1（alias test-alias）；请求未知 alias → 兜底走链 1，route_source=APP
        setApp("UPDATE gw_app SET default_route_id = 1 WHERE id = 1");
        Thread.sleep(5500); // 等 ConfigSnapshot 5s TTL 刷新，让 default_route_id 进入快照（与 Order 91 同款）
        try {
            HttpResponse<String> resp = post("/v1/chat/completions", chatBody("unknown-model", false), key);
            assertEquals(200, resp.statusCode(), "全局未命中应兜底走应用默认链: " + resp.body());
            String traceId = resp.headers().firstValue("X-Gw-Trace-Id").orElseThrow();
            String line = accessLine(traceId);
            assertNotNull(line, "应发射 access 行 traceId=" + traceId);
            JSONObject row = JSON.parseObject(line);
            assertEquals(1, row.getIntValue("routeId"));
            assertEquals("APP", row.getString("routeSource"));
        } finally {
            setApp("UPDATE gw_app SET default_route_id = NULL WHERE id = 1");
        }
    }

    @Test
    @Order(91)
    void routeBinding_keyOverride_beatsGlobalAndAppDefault() throws Exception {
        // 新增链 2（alias=bind-alias 指向 mock-b）；Key 绑定链 2：
        // 请求 bind-alias → 绑定命中走链 2（route_source=KEY）；请求 test-alias（非绑定 alias，全局存在）→ 回落全局链 1
        setApp("INSERT INTO gw_route (id, alias, max_failover, status) VALUES (2, 'bind-alias', 3, 1)");
        setApp("INSERT INTO gw_route_target (route_id, channel_id, model_id, priority, weight, degraded, enabled) VALUES (2, 2, 2, 100, 100, 0, 1)");
        setApp("UPDATE gw_api_key SET route_id = 2 WHERE app_id = 1");
        try {
            // 等 ConfigCache 5s TTL 与 Key 认证缓存 500ms 过期，让新路由/绑定进入快照
            Thread.sleep(5500);
            HttpResponse<String> hit = post("/v1/chat/completions", chatBody("bind-alias", false), key);
            assertEquals(200, hit.statusCode(), "绑定链命中应直接使用: " + hit.body());
            HttpResponse<String> fallback = post("/v1/chat/completions", chatBody("test-alias", false), key);
            assertEquals(200, fallback.statusCode(), "非绑定 alias 应回落全局: " + fallback.body());
            JSONObject hitRow = JSON.parseObject(accessLine(
                    hit.headers().firstValue("X-Gw-Trace-Id").orElseThrow()));
            assertEquals(2, hitRow.getIntValue("routeId"), "前者为绑定命中");
            assertEquals("KEY", hitRow.getString("routeSource"));
            JSONObject fallbackRow = JSON.parseObject(accessLine(
                    fallback.headers().firstValue("X-Gw-Trace-Id").orElseThrow()));
            assertEquals(1, fallbackRow.getIntValue("routeId"), "后者为全局回落");
            assertEquals("GLOBAL", fallbackRow.getString("routeSource"));
        } finally {
            setApp("UPDATE gw_api_key SET route_id = NULL WHERE app_id = 1");
            setApp("DELETE FROM gw_route_target WHERE route_id = 2");
            setApp("DELETE FROM gw_route WHERE id = 2");
        }
    }

    /**
     * access 行发射断言：按 traceId 轮询发射文件
     * logs/zone-llm-gateway.jsonl（logback AsyncAppender 异步写出），6s 超时返回 null。
     */
    private String accessLine(String traceId) throws Exception {
        java.nio.file.Path file = java.nio.file.Path.of("logs/zone-llm-gateway.jsonl");
        long deadline = System.currentTimeMillis() + 6000;
        while (System.currentTimeMillis() < deadline) {
            if (java.nio.file.Files.exists(file)) {
                for (String line : java.nio.file.Files.readAllLines(file)) {
                    if (line.contains("\"" + traceId + "\"") && line.contains("\"path\":\"/v1/chat/completions\"")) {
                        return line;
                    }
                }
            }
            Thread.sleep(150);
        }
        return null;
    }

    // ===== 批 3a US3：预算硬停（首帧前 403 budget_exceeded，非流式/流式同语义；提高预算恢复） =====

    @Test
    @Order(92)
    void budgetHardStop_shouldReturn403JsonAndRecoverOnRaise() throws Exception {
        // 日账塞入 5.00 月成本（既有行成本均为 0：mock 模型无单价），预算 1 元 + 硬停 → 拦
        setApp("INSERT INTO gw_usage_stat_day (stat_date, app_id, alias, channel_id, key_id, request_count, success_count, prompt_tokens, completion_tokens, total_tokens, cost, latency_avg_ms) " +
                "VALUES (CURDATE(), 1, 'budget-it', 2, 0, 1, 1, 1, 1, 2, 5.00, 50)");
        setApp("UPDATE gw_app SET budget_limit = 1, budget_alert_pct = 80, budget_hard_stop = 1 WHERE id = 1");
        try {
            Thread.sleep(5500); // 凭据/应用缓存与配置快照过期
            assertJsonError(post("/v1/chat/completions", chatBody("test-alias", false), key), 403, "budget_exceeded");
            assertJsonError(post("/v1/chat/completions", chatBody("test-alias", true), key), 403, "budget_exceeded");
            // 提高预算越过已用 → 恢复放行（月成本快照 60s 内仍为 5.00 < 10）
            setApp("UPDATE gw_app SET budget_limit = 10 WHERE id = 1");
            Thread.sleep(5500);
            HttpResponse<String> ok = post("/v1/chat/completions", chatBody("test-alias", false), key);
            assertEquals(200, ok.statusCode(), "提额后应恢复: " + ok.body());
        } finally {
            setApp("UPDATE gw_app SET budget_limit = NULL, budget_alert_pct = 80, budget_hard_stop = 0 WHERE id = 1");
            setApp("DELETE FROM gw_usage_stat_day WHERE app_id = 1 AND alias = 'budget-it'");
        }
    }

    private void setApp(String sql) throws Exception {
        try (Connection conn = DriverManager.getConnection(TEST_DB_URL, "root", "rootroot");
             Statement st = conn.createStatement()) {
            st.execute(sql);
        }
    }

    /**
     * QPM 计数按自然分钟重置：连发的请求跨过整分时，后面的请求会落进新窗口而不再被限流。
     * 快到整分时先等到下一分钟开头再连发，避免用例随运行时刻偶发失败。
     */
    private static void waitUntilMinuteHead() throws InterruptedException {
        int secondOfMinute = LocalTime.now().getSecond();
        if (secondOfMinute >= 55) {
            Thread.sleep((62 - secondOfMinute) * 1000L);
        }
    }

    /**
     * 查询单行：返回结果集第一行（列名小写），没有行返回 null。
     */
    private JSONObject queryRow(String sql) throws Exception {
        try (Connection conn = DriverManager.getConnection(TEST_DB_URL, "root", "rootroot");
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            if (!rs.next()) {
                return null;
            }
            ResultSetMetaData meta = rs.getMetaData();
            JSONObject row = new JSONObject();
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                row.put(meta.getColumnLabel(i).toLowerCase(Locale.ROOT), rs.getObject(i));
            }
            return row;
        }
    }

    /**
     * 轮询单行（计量线程异步累加），6s 超时返回 null。
     */
    private JSONObject awaitRow(String sql) throws Exception {
        long deadline = System.currentTimeMillis() + 6000;
        JSONObject row = queryRow(sql);
        while (row == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(150);
            row = queryRow(sql);
        }
        return row;
    }

    /**
     * 首帧前失败的响应：真实状态码 + JSON 错误体（OpenAI 形态）。
     */
    private static void assertJsonError(HttpResponse<String> resp, int status, String code) {
        assertEquals(status, resp.statusCode(), resp.body());
        assertTrue(resp.headers().firstValue("Content-Type").orElse("").startsWith("application/json"),
                "Content-Type=" + resp.headers().firstValue("Content-Type").orElse(""));
        assertEquals(code, JSON.parseObject(resp.body()).getJSONObject("error").getString("code"));
    }

    /**
     * 失败访问行：code 为状态码，msg 与 gwCode 为错误码。
     */
    private static void assertFailureLine(JSONObject row, String code, String gwCode) {
        assertNotNull(row, "应有失败访问行");
        assertEquals(code, row.getString("code"), row.toJSONString());
        assertEquals(gwCode, row.getString("gwCode"), row.toJSONString());
        assertEquals(gwCode, row.getString("msg"), row.toJSONString());
    }

    /**
     * 读响应体首字节（带超时：首帧迟迟不到时让用例明确失败，而不是挂住）。
     */
    private static int readFirstByte(InputStream body) throws Exception {
        FutureTask<Integer> read = new FutureTask<>(body::read);
        Thread.ofVirtual().name("itest-first-byte").start(read);
        try {
            return read.get(10, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            read.cancel(true);
            throw e;
        }
    }
}
