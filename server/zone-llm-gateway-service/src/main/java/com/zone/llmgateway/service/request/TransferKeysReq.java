package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 密钥移交请求（历史用量保留原归属）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "密钥移交请求")
public class TransferKeysReq extends BaseRequest {

    @NotNull(message = "fromMemberId 必填")
    @Schema(description = "移交方成员 id")
    private Long fromMemberId;

    @NotNull(message = "toMemberId 必填")
    @Schema(description = "接收方成员 id（须启用中）")
    private Long toMemberId;

    public TransferKeysReq() {
    }

    public TransferKeysReq(Long fromMemberId, Long toMemberId) {
        this.fromMemberId = fromMemberId;
        this.toMemberId = toMemberId;
    }
}
