package com.zone.llmgateway.service.request;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 应用分页查询（keyword 匹配 name/appCode）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class AppPageReq extends PageReq {

    private String keyword;
}
