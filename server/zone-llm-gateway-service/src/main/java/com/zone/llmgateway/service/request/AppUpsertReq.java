package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 应用创建/更新请求（部分更新语义：null 字段保持原值；appCode 创建必填且不可改）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class AppUpsertReq extends BaseRequest {

    /**
     * 更新时必填；创建置空由服务端生成
     */
    private Long id;
    private String appCode;
    private String name;
    private Integer status;
    private Integer qpmLimit;
    private Integer concurrencyLimit;
    private Long dailyTokenQuota;
    private Long monthlyTokenQuota;
    private String remark;
}
