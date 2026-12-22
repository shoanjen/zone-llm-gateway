package com.zone.llmgateway.domain;

/**
 * 数据面错误码（docs/01 §7.2，spec data-plane R5）：OpenAI 风格错误体的语义来源。
 * 仅数据面语义；管理面错误契约见 spec admin-api-contract（ZoneResult/BIZ 码体系）。
 */
public enum GatewayErrorCode {

    // ---- 数据面鉴权 ----
    INVALID_API_KEY(401, "invalid_api_key", "authentication_error"),
    APP_DISABLED(403, "app_disabled", "permission_error"),

    // ---- 治理 ----
    QUOTA_EXCEEDED(403, "quota_exceeded", "permission_error"),
    /** 批 3a：预算硬停命中（项目/团队月度金额预算越过，不可重试语义） */
    BUDGET_EXCEEDED(403, "budget_exceeded", "permission_error"),
    RATE_LIMITED(429, "rate_limit_exceeded", "rate_limit_error"),
    ALL_RATE_LIMITED(429, "all_channels_rate_limited", "rate_limit_error"),

    // ---- 请求语义 ----
    BAD_REQUEST(400, "invalid_request_error", "invalid_request_error"),
    ROUTE_NOT_FOUND(404, "model_not_found", "invalid_request_error"),

    // ---- 路由容灾 ----
    ALL_CHANNELS_FAILED(502, "all_channels_failed", "gateway_error"),
    UPSTREAM_TIMEOUT(504, "upstream_timeout", "gateway_error"),
    UPSTREAM_ERROR(502, "upstream_error", "gateway_error"),

    // ---- 网关内部 ----
    INTERNAL_ERROR(500, "internal_error", "gateway_error");

    private final int httpStatus;
    private final String code;
    private final String type;

    GatewayErrorCode(int httpStatus, String code, String type) {
        this.httpStatus = httpStatus;
        this.code = code;
        this.type = type;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String code() {
        return code;
    }

    public String type() {
        return type;
    }
}
