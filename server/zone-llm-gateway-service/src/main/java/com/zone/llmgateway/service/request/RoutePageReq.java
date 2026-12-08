package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 路由分页查询（keyword 匹配 name/alias/remark）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "路由分页查询请求")
public class RoutePageReq extends PageReq {

    @Schema(description = "关键字（匹配 name/alias/remark）")
    private String keyword;
}
