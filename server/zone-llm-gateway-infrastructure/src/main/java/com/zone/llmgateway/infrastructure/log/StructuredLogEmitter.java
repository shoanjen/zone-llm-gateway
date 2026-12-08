package com.zone.llmgateway.infrastructure.log;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.domain.event.UsageRecorded;
import com.zone.middleware.log.ZoneLog;
import com.zone.middleware.log.ZoneTraceContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * 结构化事件发射器：
 * 向 zone-log-platform 发射接口请求行（通用接口日志库契约：单表 common_log 十字段
 * time/appName/path/method/code/traceId/reqId/msg/class/attrs——前九列为显式键，领域打点平铺
 * 由采集端自动归 attrs），经独立 logback logger {@code ZLOG_STRUCTURED} 直写
 * {@code logs/zone-llm-gateway.jsonl}（映射基准：平台接入规范 §5，2026-12-05 通用接口日志库迁移）。
 *
 * <p>本类为 zone-log-adoption「ZoneLog 门面统一埋点」的<b>唯一登记豁免点</b>（ZoneLog JSON
 * 输出为固定字段集，不承载业务打点扩展键）；通道外业务日志一律走 ZoneLog 门面，
 * 勿在其他业务类复制本模式。audit/诊断/配额预警行均已退役（接口请求行足以诊断，owner 裁决）。</p>
 */
@Service
public class StructuredLogEmitter {

    /**
     * 豁免专用 logger（平台发射通道，见类注释；全仓 LoggerFactory 直用仅此处；实例字段便于测试注入）
     */
    private final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger("ZLOG_STRUCTURED");

    private final String appName;

    public StructuredLogEmitter(@Value("${spring.application.name:zone-llm-gateway}") String appName) {
        this.appName = appName;
    }

    /**
     * access 行：每次数据面调用一条（成功与失败），字段映射 = 通用 common_log 契约
     * （method=HTTP 方法 POST、调用模式落 attrs.callMode、领域字段平铺 → attrs、attempts 原样数组；
     * 失败行经 logger WARN 记录供 Grafana 错误率口径）。
     */
    public void emitAccess(UsageRecorded ev) {
        try {
            boolean ok = ev.getHttpStatus() < 400;
            JSONObject line = base(ev.getTraceId(), ZoneTraceContext.getReqId(),
                    ev.getPath(), "POST", String.valueOf(ev.getHttpStatus()),
                    ok ? "OK" : firstNonBlank(ev.getGwCode(), "FAILED"));
            line.put("class", "");
            // —— 领域打点（Vector 自动归 attrs）——
            line.put("appId", ev.getAppId());
            line.put("appKeyId", ev.getApiKeyId());
            line.put("clientIp", nullToBlank(ev.getClientIp()));
            line.put("alias", nullToBlank(ev.getAlias()));
            line.put("routeId", ev.getRouteId());
            line.put("routeSource", nullToBlank(ev.getRouteSource()));
            line.put("channelId", ev.getChannelId());
            line.put("upstreamModel", nullToBlank(ev.getUpstreamModel()));
            line.put("promptTokens", ev.getPromptTokens());
            line.put("completionTokens", ev.getCompletionTokens());
            line.put("totalTokens", ev.getTotalTokens());
            line.put("estimated", ev.isEstimated());
            line.put("cost", ev.getCost() == null ? BigDecimal.ZERO : ev.getCost());
            line.put("ttftMs", ev.getTtftMs());
            line.put("latencyMs", ev.getLatencyMs());
            line.put("retried", ev.getRetried());
            line.put("gwCode", nullToBlank(ev.getGwCode()));
            line.put("attempts", parseAttempts(ev.getAttemptsJson()));
            line.put("summary", nullToBlank(ev.getSummary()));
            line.put("callMode", ev.getTtftMs() != null ? "stream" : "sync");
            write(line, ok);
        } catch (Exception e) {
            ZoneLog.warn("StructuredLogEmitter", "emitAccess", "access 行发射失败 traceId={}: {}",
                    ev.getTraceId(), e.toString());
        }
    }

    // ===== 内部 =====

    private JSONObject base(String traceId, String reqId, String path, String method, String code, String msg) {
        JSONObject o = new JSONObject();
        o.put("time", System.currentTimeMillis());
        o.put("appName", appName);
        o.put("path", nullToBlank(path));
        o.put("method", method);
        o.put("code", code);
        o.put("traceId", nullToBlank(traceId));
        o.put("reqId", nullToBlank(reqId));
        o.put("msg", msg);
        return o;
    }

    private void write(JSONObject line, boolean useInfo) {
        String json = line.toString();
        if (useInfo) {
            log.info(json);
        } else {
            log.warn(json);
        }
    }

    private Object parseAttempts(String attemptsJson) {
        if (attemptsJson == null || attemptsJson.isBlank()) {
            return new JSONArray();
        }
        try {
            return JSON.parse(attemptsJson);
        } catch (Exception e) {
            return attemptsJson; // 非数组形态原样落 attrs，不丢
        }
    }

    private String nullToBlank(String v) {
        return v == null ? "" : v;
    }

    private String firstNonBlank(String a, String b) {
        return (a != null && !a.isBlank()) ? a : b;
    }
}
