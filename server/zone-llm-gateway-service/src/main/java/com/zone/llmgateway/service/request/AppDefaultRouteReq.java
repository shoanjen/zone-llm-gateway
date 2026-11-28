package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 应用默认路由设置（routeId=null 清除；非 null 须存在且启用）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class AppDefaultRouteReq extends BaseRequest {

    @NotNull(message = "id 必填")
    private Long id;
    private Long routeId;
}
