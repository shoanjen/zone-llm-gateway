package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record ModelRes(Long id, Long channelId, String modelName, String capability, Integer contextLength,
                       java.math.BigDecimal priceIn, java.math.BigDecimal priceOut, Integer status, boolean enabled,
                       String remark) {
}
