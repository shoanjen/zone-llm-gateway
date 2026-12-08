package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "监控渠道健康出参")
public record MonitorChannelRes(
            @Schema(description = "渠道 id") Long channelId,
            @Schema(description = "渠道编码") String code,
            @Schema(description = "渠道名称") String name,
            @Schema(description = "厂商编码") String provider,
            @Schema(description = "健康状态（online/blacklist/disabled/unconfigured）") String health,
            @Schema(description = "窗口采样数") Integer windowSamples,
            @Schema(description = "窗口失败数") Integer windowFails,
            @Schema(description = "拉黑剩余秒数") Long blacklistTtlSec,
            @Schema(description = "拉黑原因") String blacklistReason) {
}
