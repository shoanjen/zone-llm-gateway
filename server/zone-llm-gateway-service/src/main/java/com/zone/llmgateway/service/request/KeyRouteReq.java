package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 密钥路由覆盖设置（routeId=null 清除=跟随应用默认）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class KeyRouteReq extends BaseRequest {

    @NotNull(message = "keyId 必填")
    private Long keyId;
    private Long routeId;
}
