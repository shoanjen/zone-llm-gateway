package com.zone.llmgateway.domain;

import lombok.Getter;

/**
 * 网关业务异常（数据面语义）：携带 GatewayErrorCode 与可选 traceId，
 * 由 web 层数据面异常处理器转换为 OpenAI 风格错误体（{"error":{...}}）。
 */
@Getter
public class GatewayException extends RuntimeException {

    private final GatewayErrorCode errorCode;
    private final String traceId;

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
