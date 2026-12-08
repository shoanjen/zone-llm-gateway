package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 密钥启停请求（1 启用 0 禁用）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "通用启停请求")
public class StatusReq extends BaseRequest {

    @NotNull(message = "id 必填")
    @Schema(description = "资源 id")
    private Long id;

    @NotNull(message = "status 必填")
    @Schema(description = "目标状态（1 启用 0 禁用）")
    private Integer status;
}
