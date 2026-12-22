package com.zone.llmgateway.infrastructure.gateway;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.gateway.PlatformAccessQuery;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.common.util.JsonUtil;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * 平台 access 行查询实现（通用接口日志库单表 common_log，path 过滤排除 quota_warning 语义行）：
 * ClickHouse HTTP（127.0.0.1:4703，凭据读凭据文件 CLICKHOUSE_PASSWORD），
 * 子查询按 traceId 去重（LIMIT 1 BY，at-least-once 兜底）后外层聚合；
 * 失败抛定码业务异常（BUSINESS_FAILED），调用方留痕跳过当日纠偏。
 */
@Service
public class PlatformAccessQueryImpl implements PlatformAccessQuery {

    private static final String APP_NAME = "zone-llm-gateway";
    private static final Duration HTTP_TIMEOUT = Duration.ofSeconds(30);

    private final GatewayProperties props;
    private final HttpClient http;
    /** 批 3a US5：公开别名集（与实时 upsert 同规则）；null=保守仅折 model_not_found/空别名 */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.zone.llmgateway.domain.repository.GatewayConfigRepository configRepository;

    public PlatformAccessQueryImpl(GatewayProperties props) {
        this.props = props;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @Override
    public List<AccessDailyRow> dailyAggregation(LocalDate date) {
        String sql = """
                SELECT appId, alias, channelId, keyId, count() AS requestCount,
                       countIf(ok) AS successCount,
                       sum(promptTokens) AS promptTokens,
                       sum(completionTokens) AS completionTokens,
                       sum(totalTokens) AS totalTokens,
                       sum(cost) AS cost,
                       round(avgIf(ttftMs, ttftMs > 0)) AS ttftAvgMs,
                       round(avg(latencyMs)) AS latencyAvgMs
                FROM (
                    SELECT JSONExtractInt(attrs, 'appId') AS appId,
                           -- 批 3a US5/D7 与实时 upsert 同规则：未知/空别名折叠保留桶（否则重算覆盖打回原形）
                           %3$s AS alias,
                           JSONExtractInt(attrs, 'appKeyId') AS keyId,
                           JSONExtractInt(attrs, 'channelId') AS channelId,
                           toInt64OrNull(code) < 400 AS ok,
                           JSONExtractInt(attrs, 'promptTokens') AS promptTokens,
                           JSONExtractInt(attrs, 'completionTokens') AS completionTokens,
                           JSONExtractInt(attrs, 'totalTokens') AS totalTokens,
                           JSONExtractFloat(attrs, 'cost') AS cost,
                           JSONExtractInt(attrs, 'ttftMs') AS ttftMs,
                           JSONExtractInt(attrs, 'latencyMs') AS latencyMs
                    FROM zlog.common_log
                    WHERE toDate(time) = '%1$s' AND appName = '%2$s' AND path = '/v1/chat/completions'
                      AND JSONExtractInt(attrs, 'appId') > 0
                    ORDER BY time ASC
                    LIMIT 1 BY traceId
                )
                GROUP BY appId, alias, channelId, keyId
                FORMAT JSON
                """.formatted(date, APP_NAME, aliasFoldExpr());

        String body = execute(sql);
        return parseRows(body);
    }

    /** 折叠表达式：model_not_found/空别名恒折；失败行（gwCode 非空非 ok）别名不在公开集内亦折（FR-016）。 */
    private String aliasFoldExpr() {
        String base = "JSONExtractString(attrs, 'alias')";
        String inner = base;
        java.util.Collection<String> aliases = knownAliases();
        if (aliases != null) {
            String in = aliases.stream()
                    .filter(a -> a != null && a.matches("[A-Za-z0-9._:\\-]{1,64}"))
                    .map(a -> "'" + a + "'")
                    .sorted()
                    .collect(java.util.stream.Collectors.joining(","));
            String unknownSet = in.isEmpty() ? "1 = 1" : base + " NOT IN (" + in + ")";
            inner = "if(JSONExtractString(attrs, 'gwCode') NOT IN ('', 'ok') AND " + unknownSet
                    + ", '_unknown', " + base + ")";
        }
        return "if(JSONExtractString(attrs, 'gwCode') = 'model_not_found', '_unknown', "
                + "if(" + base + " = '', '_unknown', " + inner + "))";
    }

    private java.util.Collection<String> knownAliases() {
        if (configRepository == null) {
            return null;
        }
        try {
            var snap = configRepository.snapshot();
            return snap == null ? null : java.util.Set.copyOf(snap.routesByAlias().keySet());
        } catch (Exception e) {
            return null;
        }
    }

    private String execute(String sql) {
        try {
            String url = props.getPlatform().getChHttpUrl()
                    + "?query=" + URLEncoder.encode(sql, StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(HTTP_TIMEOUT)
                    .header("Authorization", "Basic " + Base64.getEncoder().encodeToString(
                            (props.getPlatform().getChUser() + ":" + props.getPlatform().getChPassword())
                                    .getBytes(StandardCharsets.UTF_8)))
                    .GET()
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new ZoneBusinessException(BusinessError.BUSINESS_FAILED,
                        "平台 access 查询失败 HTTP " + response.statusCode() + ": " + truncate(response.body()));
            }
            return response.body();
        } catch (ZoneBusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new ZoneBusinessException(BusinessError.BUSINESS_FAILED,
                    "平台 access 查询失败: " + e.toString());
        }
    }

    private List<AccessDailyRow> parseRows(String body) {
        JSONObject root = JsonUtil.fromJson(body, JSONObject.class);
        JSONArray data = root.getJSONArray("data");
        List<AccessDailyRow> rows = new ArrayList<>();
        if (data == null) {
            return rows;
        }
        for (int i = 0; i < data.size(); i++) {
            JSONObject r = data.getJSONObject(i);
            rows.add(new AccessDailyRow(
                    r.getLong("appId"),
                    r.getString("alias") == null ? "" : r.getString("alias"),
                    // 无渠道（失败行）统一记 0，与实时聚合一致；唯一键 (stat_date, app_id, alias, channel_id, key_id) 去重才生效
                    r.getLong("channelId") == null ? 0L : r.getLong("channelId"),
                    r.getLong("keyId") == null ? 0L : r.getLong("keyId"),
                    r.getLongValue("requestCount"),
                    r.getLongValue("successCount"),
                    r.getLongValue("promptTokens"),
                    r.getLongValue("completionTokens"),
                    r.getLongValue("totalTokens"),
                    BigDecimal.valueOf(r.getDoubleValue("cost")).setScale(4, RoundingMode.HALF_UP),
                    nullableInt(r, "ttftAvgMs"),
                    nullableInt(r, "latencyAvgMs")));
        }
        return rows;
    }

    private Integer nullableInt(JSONObject r, String key) {
        Object v = r.get(key);
        return v == null ? null : r.getIntValue(key);
    }

    private String truncate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 200 ? s.substring(0, 200) : s;
    }
}
