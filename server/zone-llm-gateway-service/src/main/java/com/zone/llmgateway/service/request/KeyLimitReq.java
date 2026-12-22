package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 密钥限额保存请求（批 3a US4）：三项独立可空——null=清除该限额（不设限）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "密钥限额保存请求")
public class KeyLimitReq extends BaseRequest {

    @NotNull(message = "id 必填")
    @Schema(description = "密钥 id")
    private Long id;

    @Min(value = 1, message = "qpmLimit 须 ≥ 1 或置空")
    @Schema(description = "每分钟调用上限（null=不设限）")
    private Integer qpmLimit;

    @Min(value = 1, message = "concurrencyLimit 须 ≥ 1 或置空")
    @Schema(description = "并发上限（null=不设限）")
    private Integer concurrencyLimit;

    @Min(value = 1, message = "dailyTokenQuota 须 ≥ 1 或置空")
    @Schema(description = "每日 token 上限（null=不设限）")
    private Long dailyTokenQuota;
}
