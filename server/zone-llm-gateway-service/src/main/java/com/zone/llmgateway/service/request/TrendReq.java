package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 趋势查询请求（days 缺省 7）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class TrendReq extends BaseRequest {

    private int days = 7;
}
