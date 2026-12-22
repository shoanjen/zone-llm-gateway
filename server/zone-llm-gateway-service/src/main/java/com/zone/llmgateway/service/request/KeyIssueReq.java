package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 密钥签发请求（名称缺省兜底 default；owner 可选 ≤64；routeId 可选须启用）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "密钥签发请求")
public class KeyIssueReq extends BaseRequest {

    @NotNull(message = "appId 必填")
    @Schema(description = "所属应用 id")
    private Long appId;
    @Schema(description = "密钥名称（缺省 default）")
    private String name;
    @Schema(description = "归属人（≤64，可选）")
    private String owner;
    @Schema(description = "绑定路由 id（可选，须启用）")
    private Long routeId;
    @Schema(description = "过期时间（可选）")
    private LocalDateTime expireAt;
    @jakarta.validation.constraints.Min(value = 1, message = "qpmLimit 须 ≥ 1")
    @Schema(description = "批 3a：每分钟上限（可选，null=不设限）")
    private Integer qpmLimit;
    @jakarta.validation.constraints.Min(value = 1, message = "concurrencyLimit 须 ≥ 1")
    @Schema(description = "批 3a：并发上限（可选）")
    private Integer concurrencyLimit;
    @jakarta.validation.constraints.Min(value = 1, message = "dailyTokenQuota 须 ≥ 1")
    @Schema(description = "批 3a：每日 token 上限（可选）")
    private Long dailyTokenQuota;
}
