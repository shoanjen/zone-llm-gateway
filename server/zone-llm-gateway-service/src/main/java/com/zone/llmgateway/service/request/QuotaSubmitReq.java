package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 提额申请提交（批 3b US2）：仅上调语义，现值服务端读取。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "提额申请提交请求")
public class QuotaSubmitReq extends BaseRequest {

    @NotNull(message = "appId 必填")
    @Schema(description = "目标项目 id")
    private Long appId;

    @NotBlank(message = "field 必填")
    @Pattern(regexp = "MONTHLY_QUOTA|DAILY_QUOTA|BUDGET", message = "field 须为 MONTHLY_QUOTA/DAILY_QUOTA/BUDGET")
    @Schema(description = "提额目标字段")
    private String field;

    @NotNull(message = "desiredValue 必填")
    @jakarta.validation.constraints.DecimalMin(value = "1", message = "目标值须为正数")
    @Schema(description = "期望值（token 数或预算元，BUDGET 两位小数）")
    private java.math.BigDecimal desiredValue;

    @Size(max = 256, message = "事由不超过 256 字符")
    @Schema(description = "申请事由")
    private String reason;
}
