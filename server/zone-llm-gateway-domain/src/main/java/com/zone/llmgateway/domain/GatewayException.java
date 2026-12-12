package com.zone.llmgateway.domain;

import com.zone.llmgateway.domain.valueobject.UpstreamAttempt;
import lombok.Getter;

import java.util.ArrayList;
import java.util.List;

/**
 * 网关业务异常（数据面语义）：携带 GatewayErrorCode 与可选 traceId，
 * 由 web 层数据面异常处理器转换为 OpenAI 风格错误体（{"error":{...}}）。
 */
@Getter
public class GatewayException extends RuntimeException {

    private final GatewayErrorCode errorCode;
    private final String traceId;
    private final List<UpstreamAttempt> attempts = new ArrayList<>();

    /**
     * 附带每跳上游尝试（容灾链路归因），返回自身便于抛出前链式调用。
     *
     * @param attempts 按尝试顺序的每跳结果；null 视为没有尝试
     * @return 当前异常实例
     */
    public GatewayException withAttempts(List<UpstreamAttempt> attempts) {
        this.attempts.clear();
        if (attempts != null) {
            this.attempts.addAll(attempts);
        }
        return this;
    }

    /**
     * 每跳上游尝试（容灾链路归因），按尝试顺序；没有则空列表。
     *
     * @return 不可变的尝试列表
     */
    public List<UpstreamAttempt> getAttempts() {
        return List.copyOf(attempts);
    }

    public GatewayException(GatewayErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
        this.traceId = null;
    }

    public GatewayException(GatewayErrorCode errorCode, String message, String traceId) {
        super(message);
        this.errorCode = errorCode;
        this.traceId = traceId;
    }

    public GatewayException(GatewayErrorCode errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
        this.traceId = null;
    }
}
