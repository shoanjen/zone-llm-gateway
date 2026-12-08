package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 趋势查询请求（days 缺省 7）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "趋势查询请求")
public class TrendReq extends BaseRequest {

    @Schema(description = "统计天数（缺省 7）")
    private int days = 7;
}
