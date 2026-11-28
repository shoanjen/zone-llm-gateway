package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 密钥归属人补录（仅 owner 为 NULL 的密钥可补录；已设置不可修改）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class KeyOwnerReq extends BaseRequest {

    @NotNull(message = "keyId 必填")
    private Long keyId;
    private String owner;
}
