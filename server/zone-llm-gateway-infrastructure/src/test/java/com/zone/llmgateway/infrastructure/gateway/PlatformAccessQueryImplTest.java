package com.zone.llmgateway.infrastructure.gateway;

import com.sun.net.httpserver.HttpServer;
import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.gateway.PlatformAccessQuery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 夜间聚合查询（ClickHouse HTTP）：SQL 口径与响应行映射。
 * 平台以本机 HttpServer 桩替代，记录收到的 query 原文。
 */
class PlatformAccessQueryImplTest {

    private static final String EMPTY_RESULT = "{\"meta\":[],\"data\":[],\"rows\":0}";

    private HttpServer server;
    private final AtomicReference<String> capturedSql = new AtomicReference<>();
    private volatile String responseBody = EMPTY_RESULT;
    private PlatformAccessQueryImpl query;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String rawQuery = exchange.getRequestURI().getRawQuery();
            capturedSql.set(URLDecoder.decode(rawQuery.substring("query=".length()), StandardCharsets.UTF_8));
            byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        GatewayProperties props = new GatewayProperties();
        props.getPlatform().setChHttpUrl("http://127.0.0.1:" + server.getAddress().getPort());
        query = new PlatformAccessQueryImpl(props);
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void dailyAggregation_shouldOnlyQueryRowsWithApp() {
        List<PlatformAccessQuery.AccessDailyRow> rows = query.dailyAggregation(LocalDate.of(2026, 12, 12));
        assertTrue(rows.isEmpty());
        String sql = capturedSql.get();
        assertTrue(sql.contains("JSONExtractInt(attrs, 'appId') > 0"), "认证失败的行没有应用，不进统计: " + sql);
        assertTrue(sql.contains("path = '/v1/chat/completions'"));
        assertTrue(sql.contains("toDate(time) = '2026-12-12'"));
    }

    @Test
    void dailyAggregation_shouldFoldUnknownAliasToReservedBucket() {
        // 与实时 upsert 同规则（D7）：gwCode=model_not_found 的行别名折叠 _unknown，重算覆盖不打回原形
        query.dailyAggregation(LocalDate.of(2026, 12, 12));
        String sql = capturedSql.get();
        assertTrue(sql.contains("if(JSONExtractString(attrs, 'gwCode') = 'model_not_found', '_unknown'"),
                "重算 SQL 应含保留桶折叠: " + sql);
    }

    @Test
    void dailyAggregation_shouldGroupByKeyIdDimension() {
        // 批 3a D1：重算按 appKeyId 分组（CH attrs 已带 appKeyId），缺省归 0=未归因
        List<PlatformAccessQuery.AccessDailyRow> rows = query.dailyAggregation(LocalDate.of(2026, 12, 12));
        String sql = capturedSql.get();
        assertTrue(sql.contains("JSONExtractInt(attrs, 'appKeyId') AS keyId"), "内层应抽 appKeyId: " + sql);
        assertTrue(sql.contains("GROUP BY appId, alias, channelId, keyId"), "分组键须含 keyId: " + sql);
    }

    @Test
    void dailyAggregation_shouldMapKeyIdToRow() {
        responseBody = """
                {"meta":[],"data":[{"appId":"1","alias":"a","channelId":"3","keyId":"9","requestCount":"2","successCount":"2",\
                "promptTokens":"1","completionTokens":"1","totalTokens":"2","cost":"0.1","ttftAvgMs":"5","latencyAvgMs":"50"}],"rows":1}\
                """;
        List<PlatformAccessQuery.AccessDailyRow> rows = query.dailyAggregation(LocalDate.of(2026, 12, 12));
        assertEquals(9L, rows.get(0).keyId());
    }

    @Test
    void dailyAggregation_shouldReadMissingChannelAsZero() {
        // 失败行没有渠道：平台侧取整得 0；响应里即便为 null 也按 0 落统计表（与实时聚合一致）
        responseBody = """
                {"meta":[],"data":[{"appId":"1","alias":"a","channelId":null,"requestCount":"2","successCount":"0",\
                "promptTokens":"0","completionTokens":"0","totalTokens":"0","cost":"0","ttftAvgMs":null,"latencyAvgMs":"10"}],"rows":1}\
                """;
        List<PlatformAccessQuery.AccessDailyRow> rows = query.dailyAggregation(LocalDate.of(2026, 12, 12));
        assertEquals(1, rows.size());
        assertEquals(0L, rows.get(0).channelId());
        assertEquals(2, rows.get(0).requestCount());
        assertEquals(0, rows.get(0).successCount());
        assertEquals(10, rows.get(0).latencyAvgMs());
    }
}
