package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 路由创建/更新请求（alias 创建必填且创建后不可改；name 缺省兜底 alias）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class RouteUpsertReq extends BaseRequest {

    /**
     * 更新时必填
     */
    private Long id;
    private String alias;
    private String name;
    private Integer maxFailover;
    private Integer status;
    private String remark;
}
