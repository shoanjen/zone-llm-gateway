package com.zone.llmgateway.service.request;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 路由分页查询（keyword 匹配 name/alias/remark）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class RoutePageReq extends PageReq {

    private String keyword;
}
