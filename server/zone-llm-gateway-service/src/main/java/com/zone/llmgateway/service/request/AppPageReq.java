package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 应用分页查询（keyword 匹配 name/appCode）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "应用分页查询请求")
public class AppPageReq extends PageReq {

    @Schema(description = "关键字（匹配 name/appCode）")
    private String keyword;
}
