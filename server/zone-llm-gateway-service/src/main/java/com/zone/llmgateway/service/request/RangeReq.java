package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 统计区间请求（from/to 日期 yyyy-MM-dd，语义与既有缺省一致）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class RangeReq extends BaseRequest {

    private String from;
    private String to;
}
