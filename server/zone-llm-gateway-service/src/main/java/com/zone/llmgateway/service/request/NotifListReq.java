package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 通知列表请求（onlyUnread 缺省 false，limit 缺省 50）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class NotifListReq extends BaseRequest {

    private boolean onlyUnread;
    private int limit = 50;
}
