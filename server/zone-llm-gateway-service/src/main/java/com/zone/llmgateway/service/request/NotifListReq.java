package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 通知列表请求（onlyUnread 缺省 false，limit 缺省 50）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "通知列表请求")
public class NotifListReq extends BaseRequest {

    @Schema(description = "仅未读（缺省 false）")
    private boolean onlyUnread;
    @Schema(description = "条数上限（缺省 50）")
    private int limit = 50;
}
