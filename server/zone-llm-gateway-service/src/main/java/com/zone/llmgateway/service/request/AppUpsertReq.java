package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 应用创建/更新请求（部分更新语义：null 字段保持原值；appCode 创建必填且不可改）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "应用创建/更新请求（部分更新语义：null 保持原值）")
public class AppUpsertReq extends BaseRequest {

    /**
     * 更新时必填；创建置空由服务端生成
     */
    @Schema(description = "应用 id（更新必填，创建留空）")
    private Long id;
    @Schema(description = "应用编码（创建必填且不可改）")
    private String appCode;
    @Schema(description = "应用名称")
    private String name;
    @Schema(description = "状态（1 启用 0 停用）")
    private Integer status;
    @Schema(description = "QPM 限流（次/分钟，空=网关默认 60）")
    private Integer qpmLimit;
    @Schema(description = "并发上限（空=默认 10）")
    private Integer concurrencyLimit;
    @Schema(description = "日 token 配额（空=不限）")
    private Long dailyTokenQuota;
    @Schema(description = "月 token 配额（空=不限）")
    private Long monthlyTokenQuota;
    @Schema(description = "备注")
    private String remark;
    @Schema(description = "归属团队 id（创建缺省=默认团队；更新 null=保持原值）")
    private Long teamId;
}
