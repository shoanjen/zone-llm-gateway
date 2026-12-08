package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "探活结果出参")
public record ProbeRes(
            @Schema(description = "渠道 id") Long channelId,
            @Schema(description = "渠道编码") String code,
            @Schema(description = "是否在线") Boolean online,
            @Schema(description = "失败原因") String reason,
            @Schema(description = "时延（毫秒）") Long latencyMs) {
}
