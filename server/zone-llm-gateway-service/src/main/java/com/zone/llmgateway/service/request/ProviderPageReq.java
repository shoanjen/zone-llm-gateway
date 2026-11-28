package com.zone.llmgateway.service.request;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 厂商分页查询（keyword 匹配 display_name/code/adapter/base_url）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ProviderPageReq extends PageReq {

    private String keyword;
}
