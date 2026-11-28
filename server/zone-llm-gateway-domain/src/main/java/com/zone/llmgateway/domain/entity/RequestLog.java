package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 请求日志（保留 90 天）。
 */
@Data
public class RequestLog {

    private Long id;

    private String traceId;
    private Long appId;
    private Long apiKeyId;
    private String clientIp;
    private String alias;
    private Long routeId;
    /**
     * 解析来源：KEY/APP/GLOBAL（绑定解析观测）
     */
    private String routeSource;
    private Long channelId;
    private String upstreamModel;
    private Integer httpStatus;
    private String gwCode;
    private Integer promptTokens;
    private Integer completionTokens;
    private Integer totalTokens;
    /**
     * 1=usage 为估算
     */
    private Integer estimated;
    /**
     * 成本快照（元）
     */
    private BigDecimal cost;
    private Integer ttftMs;
    private Integer latencyMs;
    private Integer retried;
    private String attemptsJson;
    private String summary;
    private LocalDateTime createdAt;

    // ===== 业务规则（自 MeterCollector/GatewayPipeline 提炼） =====

    public boolean isSuccess() {
        return httpStatus != null && httpStatus >= 200 && httpStatus < 300;
    }
}
