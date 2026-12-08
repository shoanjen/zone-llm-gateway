package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 密钥分页工作台（keyword 匹配名称/掩码前缀/归属人）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "密钥分页请求")
public class KeyPageReq extends PageReq {

    @NotNull(message = "appId 必填")
    @Schema(description = "所属应用 id")
    private Long appId;
    @Schema(description = "关键字（匹配名称/掩码前缀/归属人）")
    private String keyword;
    @Schema(description = "状态过滤（1 启用 0 禁用）")
    private Integer status;
}
