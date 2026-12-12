package com.zone.llmgateway.domain.valueobject;

/**
 * 单跳上游尝试（容灾链路归因）：随 {@link com.zone.llmgateway.domain.GatewayException} 带出，
 * 供失败访问行逐跳记录。
 *
 * @param channelId   渠道 id
 * @param channelCode 渠道编码
 * @param outcome     本跳结果：{@code ok} / {@code http_<状态码>} / {@code timeout} / {@code network}
 * @param costMs      本跳耗时（毫秒）
 */
public record UpstreamAttempt(Long channelId, String channelCode, String outcome, int costMs) {
}
