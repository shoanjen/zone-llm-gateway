package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 配额 checkpoint（Redis 为实时真源）。
 */
@Data
public class QuotaCheckpoint {

    public static final int PERIOD_DAY = 1;
    public static final int PERIOD_MONTH = 2;
    private Long id;
    private Long appId;
    /**
     * 1=日 2=月
     */
    private Integer periodType;
    /**
     * 2026-11-13 / 2026-11
     */
    private String period;

    // ===== 业务规则（自 QuotaService 提炼） =====
    private Long tokensUsed;
    private LocalDateTime updatedAt;

    /**
     * 累加本周期已用 token。
     */
    public void accumulate(long deltaTokens) {
        this.tokensUsed = (tokensUsed == null ? 0L : tokensUsed) + deltaTokens;
    }

    public long usedTokens() {
        return tokensUsed == null ? 0L : tokensUsed;
    }
}
