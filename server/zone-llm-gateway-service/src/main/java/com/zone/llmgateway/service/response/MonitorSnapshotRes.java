package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record MonitorSnapshotRes(long qpsRecent1m, long requests5m, double errorRate5m, long activeStreams,
                                 long activeConcurrency, long meterDropped,
                                 java.util.List<MonitorChannelRes> channels) {
}
