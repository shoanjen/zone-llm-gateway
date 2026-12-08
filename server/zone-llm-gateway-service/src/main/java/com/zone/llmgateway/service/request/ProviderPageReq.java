package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 厂商分页查询（keyword 匹配 display_name/code/adapter/base_url）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "厂商分页查询请求")
public class ProviderPageReq extends PageReq {

    @Schema(description = "关键字（匹配名称/编码/适配器/base_url）")
    private String keyword;
}
