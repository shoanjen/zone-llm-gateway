package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 门户概览出参。
 */
@Schema(description = "门户概览")
public record PortalOverviewRes(
            @Schema(description = "可见密钥数") long keyCount,
            @Schema(description = "团队项目（含配额）") List<ProjectQuota> projects) {

    /**
     * 项目配额投影。
     */
    @Schema(description = "项目配额投影")
    public record ProjectQuota(
            @Schema(description = "项目 id") Long id,
            @Schema(description = "项目名") String name,
            @Schema(description = "日 token 配额（0=不限）") Long dailyTokenQuota,
            @Schema(description = "月 token 配额（0=不限）") Long monthlyTokenQuota) {
    }
}
