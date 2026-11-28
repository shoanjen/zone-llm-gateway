package com.zone.llmgateway.domain.service;

import com.zone.llmgateway.domain.gateway.UpstreamException;

/**
 * 上游失败分类策略（spec llm-routing R2）：纯函数决定重试与拉黑动作。
 * - 4xx 非 429（请求语义错误）不可重试——换渠道结果相同，直接透传给调用方；
 * - 429 → 短拉黑（TTL=治理配置），且计入「全局限流」判定；
 * - 402 → 余额失败计数（连续 N 次触发长拉黑，阈值由治理配置）；
 * - 其余（5xx/网络/超时）可重试切换下一候选。
 */
public final class FailurePolicy {

    private FailurePolicy() {
    }

    /**
     * 是否切换下一候选重试。
     */
    public static boolean isRetryable(UpstreamException e) {
        return e.retryable();
    }

    /**
     * 是否计入「全部渠道被限流」判定（429）。
     */
    public static boolean countsAsRateLimited(UpstreamException e) {
        return e.getHttpStatus() == 429;
    }

    /**
     * 失败对应的拉黑动作。
     */
    public static BlacklistAction blacklistActionFor(UpstreamException e) {
        if (e.getHttpStatus() == 429) {
            return BlacklistAction.RATE_LIMIT;
        }
        if (e.getHttpStatus() == 402) {
            return BlacklistAction.BALANCE_FAIL;
        }
        return BlacklistAction.NONE;
    }

    /**
     * 单跳失败 gwCode（落 attempts_json 与 gw_request_log.gw_code）。
     */
    public static String failureCodeOf(UpstreamException e) {
        return e.getHttpStatus() == 0 ? (e.isTimeout() ? "timeout" : "network") : "http_" + e.getHttpStatus();
    }

    /**
     * 拉黑动作：NONE 不拉黑；RATE_LIMIT 短拉黑；BALANCE_FAIL 计数并按阈值长拉黑。
     */
    public enum BlacklistAction {NONE, RATE_LIMIT, BALANCE_FAIL}
}
