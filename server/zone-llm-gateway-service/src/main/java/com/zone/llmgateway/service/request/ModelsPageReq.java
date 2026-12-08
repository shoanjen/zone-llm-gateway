package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 模型分页查询（keyword 匹配模型名；模型工作台数据源）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "模型分页请求")
public class ModelsPageReq extends PageReq {

    @NotNull(message = "channelId 必填")
    @Schema(description = "所属渠道 id")
    private Long channelId;
    @Schema(description = "关键字（模型名模糊匹配）")
    private String keyword;
    @Schema(description = "能力过滤（chat/vision/embedding，可选）")
    private String capability;
}
