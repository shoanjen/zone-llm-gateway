package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 待批计数（顶栏徽标源，批 3b US4）。
 */
@Schema(description = "待批计数")
public record PendingCountRes(@Schema(description = "当前用户可见待批数") long count) {
}
