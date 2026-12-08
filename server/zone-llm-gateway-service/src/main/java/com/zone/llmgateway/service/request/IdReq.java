package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 单 id 资源动作（delete/status 变体等）请求基体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "单 id 资源动作请求")
public class IdReq extends BaseRequest {

    @NotNull(message = "id 必填")
    @Schema(description = "资源 id")
    private Long id;
}
