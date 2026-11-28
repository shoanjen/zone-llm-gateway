package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 渠道模型。
 */
@Data
public class Model {

    private Long id;

    private Long channelId;
    private String modelName;
    /**
     * chat/vision/embedding
     */
    private String capability;
    private Integer contextLength;
    /**
     * 元/百万 tokens
     */
    private BigDecimal priceIn;
    private BigDecimal priceOut;
    private Integer status;
    private String remark;

    // ===== 业务规则（自 ChannelController 提炼） =====

    public boolean isEnabled() {
        return status != null && status == 1;
    }

    public void disable() {
        this.status = 0;
    }

    public void enable() {
        this.status = 1;
    }

    /**
     * 单价非负不变式（计费口径，元/千 token）。
     */
    public void assertPricingValid() {
        if (priceIn != null && priceIn.signum() < 0) {
            throw new IllegalStateException("输入单价不可为负");
        }
        if (priceOut != null && priceOut.signum() < 0) {
            throw new IllegalStateException("输出单价不可为负");
        }
    }
}
