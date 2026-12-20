package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 团队创建/更新请求（部分更新语义：null 字段保持原值；code 创建必填且创建后不可变）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "团队创建/更新请求（部分更新语义）")
public class TeamUpsertReq extends BaseRequest {

    @Schema(description = "团队 id（更新必填，创建留空）")
    private Long id;

    @Size(max = 32, message = "团队编码最长 32 字符")
    @Schema(description = "团队编码（创建必填且不可改）")
    private String code;

    @Schema(description = "团队名称")
    private String name;

    @Schema(description = "状态（1 启用 0 停用）")
    private Integer status;
}
