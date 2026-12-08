package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 密钥归属人补录（仅 owner 为 NULL 的密钥可补录；已设置不可修改）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "密钥归属人补录请求")
public class KeyOwnerReq extends BaseRequest {

    @NotNull(message = "keyId 必填")
    @Schema(description = "密钥 id")
    private Long keyId;
    @Schema(description = "归属人（已设置不可改）")
    private String owner;
}
