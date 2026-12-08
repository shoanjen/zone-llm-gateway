package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 密钥路由覆盖设置（routeId=null 清除=跟随应用默认）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "密钥路由覆盖请求")
public class KeyRouteReq extends BaseRequest {

    @NotNull(message = "keyId 必填")
    @Schema(description = "密钥 id")
    private Long keyId;
    @Schema(description = "路由 id（null=清除，跟随应用默认）")
    private Long routeId;
}
