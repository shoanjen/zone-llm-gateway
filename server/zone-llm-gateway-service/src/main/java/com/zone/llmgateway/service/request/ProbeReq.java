package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

/**
 * 渠道健康探测：ids 缺省=全量渠道（与既有批量探测语义一致）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "渠道健康探测请求")
public class ProbeReq extends BaseRequest {

    @Schema(description = "渠道 id 列表（缺省=全部渠道）")
    private List<Long> ids;
}
