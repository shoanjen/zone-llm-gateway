package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 密钥启停请求（1 启用 0 禁用；禁用即时生效）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "密钥启停请求")
public class KeyStatusReq extends BaseRequest {

    @NotNull(message = "keyId 必填")
    @Schema(description = "密钥 id")
    private Long keyId;
    @NotNull(message = "status 必填")
    @Schema(description = "目标状态（1 启用 0 禁用）")
    private Integer status;
}
