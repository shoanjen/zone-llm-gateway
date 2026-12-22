package com.zone.llmgateway.domain.event;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用量已记录事件：请求结束（成功/失败）后由管道发布，异步微批落库（FR-10）。cost=事件时刻单价快照折算。
 */
@Data
@Builder
public class UsageRecorded {

    private String traceId;
    /** 请求 URI（如 /v1/chat/completions），落平台 common_log path 列 */
    private String path;
    private Long appId;
    private Long apiKeyId;
    /** 批 3a 归因：事件时刻密钥归属成员快照（0/空=未归因桶） */
    private Long ownerMemberId;
    private String clientIp;
    private String alias;
    private Long routeId;
    /**
     * 路由解析来源：KEY/APP/GLOBAL
     */
    private String routeSource;
    private Long channelId;
    private String upstreamModel;
    private int httpStatus;
    private String gwCode;
    private int promptTokens;
    private int completionTokens;
    private int totalTokens;
    private boolean estimated;
    private Integer ttftMs;
    private int latencyMs;
    private int retried;
    private String attemptsJson;
    private String summary;
    /**
     * 成本估算（元），按事件时刻模型单价快照计算
     */
    private BigDecimal cost;
    /**
     * 调用模式：stream（流式）/ sync（非流式），由发布方显式给出
     */
    private String callMode;
    private LocalDateTime createdAt;
}
