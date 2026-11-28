package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

/**
 * 渠道健康探测：ids 缺省=全量渠道（与既有批量探测语义一致）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ProbeReq extends BaseRequest {

    private List<Long> ids;
}
