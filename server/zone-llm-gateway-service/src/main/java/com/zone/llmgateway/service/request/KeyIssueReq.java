package com.zone.llmgateway.service.request;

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
public class KeyIssueReq extends BaseRequest {

    @NotNull(message = "appId 必填")
    private Long appId;
    private String name;
    private String owner;
    private Long routeId;
    private LocalDateTime expireAt;
}
