package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 密钥启停请求（1 启用 0 禁用）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class StatusReq extends BaseRequest {

    @NotNull(message = "id 必填")
    private Long id;

    @NotNull(message = "status 必填")
    private Integer status;
}
