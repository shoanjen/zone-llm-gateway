package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 密钥启停请求（1 启用 0 禁用；禁用即时生效）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class KeyStatusReq extends BaseRequest {

    @NotNull(message = "keyId 必填")
    private Long keyId;
    @NotNull(message = "status 必填")
    private Integer status;
}
