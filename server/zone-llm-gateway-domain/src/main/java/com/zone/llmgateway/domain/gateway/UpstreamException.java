package com.zone.llmgateway.domain.gateway;

import lombok.Getter;

/**
 * 上游调用异常：携带 HTTP 状态（0=网络/未达）与超时标记，并内置错误分类（可重试语义）。
 */
@Getter
public class UpstreamException extends RuntimeException {

    /**
     * 网络错误/连接失败/未达状态码
     */
    public static final int NO_HTTP = 0;

    private final int httpStatus;
    private final boolean timeout;
    /**
     * 上游响应体摘要（错误归因展示用）
     */
    private final String bodyExcerpt;

    private UpstreamException(int httpStatus, boolean timeout, String message, String bodyExcerpt, Throwable cause) {
        super(message, cause);
        this.httpStatus = httpStatus;
        this.timeout = timeout;
        this.bodyExcerpt = bodyExcerpt;
    }

    /**
     * 上游返回了错误状态码（如 429/402/500）。
     *
     * @param status 上游 HTTP 状态码
     * @param body 上游响应体（截取前 500 字符为摘要）
     * @return 异常实例
     */
    public static UpstreamException http(int status, String body) {
        String excerpt = body == null ? "" : body.substring(0, Math.min(body.length(), 500));
        return new UpstreamException(status, false, "upstream http " + status, excerpt, null);
    }

    /**
     * 超时（非流式整体超时 / 流式帧间隔超时）。
     *
     * @param detail 超时细节
     * @return 异常实例
     */
    public static UpstreamException timeout(String detail) {
        return new UpstreamException(NO_HTTP, true, "upstream timeout: " + detail, null, null);
    }

    /**
     * 网络错误（连接失败/重置等）。
     *
     * @param detail 网络错误细节
     * @param cause 底层异常
     * @return 异常实例
     */
    public static UpstreamException network(String detail, Throwable cause) {
        return new UpstreamException(NO_HTTP, false, "upstream network error: " + detail, null, cause);
    }

    /**
     * 错误分类（docs/02 §7.3）：401/402/403/429/5xx/网络/超时=可重试；400/413/422 客户端语义=不可重试。
     *
     * @param httpStatus 上游 HTTP 状态码（0=网络错误/未达状态码）
     * @return true=可重试
     */
    public static boolean isRetryable(int httpStatus) {
        if (httpStatus == NO_HTTP) {
            return true;
        }
        if (httpStatus == 400 || httpStatus == 413 || httpStatus == 422) {
            return false;
        }
        return httpStatus >= 401 || httpStatus >= 500;
    }

    /**
     * 按内置 httpStatus 判定是否可重试。
     *
     * @return true=可重试
     */
    public boolean retryable() {
        return isRetryable(httpStatus);
    }
}
