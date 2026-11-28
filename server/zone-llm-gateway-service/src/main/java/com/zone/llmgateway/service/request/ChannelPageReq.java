package com.zone.llmgateway.service.request;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 渠道分页查询（keyword 匹配 code/name/provider/base_url 及渠道下模型名——模型命中扩展由仓储实现承接）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ChannelPageReq extends PageReq {

    private String keyword;
}
