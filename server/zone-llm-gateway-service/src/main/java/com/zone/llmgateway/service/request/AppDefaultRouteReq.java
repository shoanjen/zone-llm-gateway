package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 应用默认路由设置（routeId=null 清除；非 null 须存在且启用）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "应用默认路由设置请求")
public class AppDefaultRouteReq extends BaseRequest {

    @NotNull(message = "id 必填")
    @Schema(description = "应用 id")
    private Long id;
    @Schema(description = "默认路由 id（null=清除绑定）")
    private Long routeId;
}
