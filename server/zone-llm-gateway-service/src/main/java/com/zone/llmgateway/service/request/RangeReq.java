package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 统计区间请求（from/to 日期 yyyy-MM-dd，语义与既有缺省一致）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "统计区间请求")
public class RangeReq extends BaseRequest {

    @Schema(description = "起始日期（yyyy-MM-dd）")
    private String from;
    @Schema(description = "截止日期（yyyy-MM-dd）")
    private String to;
}
