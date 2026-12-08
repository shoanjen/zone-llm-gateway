package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.Min;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 分页请求基类：page 缺省 1、size 缺省 20；钳制（size ≤200/500）由仓储实现保持既有行为。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "分页请求基类")
public class PageReq extends BaseRequest {

    @Min(value = 1, message = "page 必须 ≥ 1")
    @Schema(description = "页码（从 1 起）")
    private long page = 1;

    @Min(value = 1, message = "size 必须 ≥ 1")
    @Schema(description = "每页条数（上限由仓储钳制）")
    private long size = 20;
}
