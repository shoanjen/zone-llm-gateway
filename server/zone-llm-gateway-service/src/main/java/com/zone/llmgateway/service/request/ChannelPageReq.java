package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 渠道分页查询（keyword 匹配 code/name/provider/base_url 及渠道下模型名——模型命中扩展由仓储实现承接）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "渠道分页查询请求")
public class ChannelPageReq extends PageReq {

    @Schema(description = "关键字（匹配 code/name/provider/base_url/模型名）")
    private String keyword;
}
