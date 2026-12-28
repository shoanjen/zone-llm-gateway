package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "实时监控快照出参")
public record MonitorSnapshotRes(
            @Schema(description = "近 60s 请求数") long qpsRecent1m,
            @Schema(description = "5 分钟请求数") long requests5m,
            @Schema(description = "5 分钟错误率") double errorRate5m,
            @Schema(description = "活跃流数") long activeStreams,
            @Schema(description = "活跃并发数") long activeConcurrency,
            @Schema(description = "计量队列丢弃数（计费行）") long meterDropped,
            @Schema(description = "失败访问行队列丢弃数") long failureLinesDropped,
            @Schema(description = "失败访问行超每秒上限抑制数") long failureLinesSuppressed,
            @Schema(description = "审计队列丢弃/仅计数总数（批 4）") long droppedAudits,
            @Schema(description = "渠道健康列表") java.util.List<MonitorChannelRes> channels) {
}
