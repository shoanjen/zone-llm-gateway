package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 路由创建/更新请求（alias 创建必填且创建后不可改；name 缺省兜底 alias）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "路由创建/更新请求")
public class RouteUpsertReq extends BaseRequest {

    /**
     * 更新时必填
     */
    @Schema(description = "路由 id（更新必填）")
    private Long id;
    @Schema(description = "对外模型别名（创建必填且不可改）")
    private String alias;
    @Schema(description = "路由名称（缺省=alias）")
    private String name;
    @Schema(description = "单次容灾最大尝试数")
    private Integer maxFailover;
    @Schema(description = "状态（1 启用 0 停用）")
    private Integer status;
    @Schema(description = "备注")
    private String remark;
}
