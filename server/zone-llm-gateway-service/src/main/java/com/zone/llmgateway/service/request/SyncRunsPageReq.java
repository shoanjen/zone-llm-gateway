package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.llmgateway.service.request.PageReq;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 同步历史分页请求（sourceType 可空=全部）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "同步历史分页请求")
public class SyncRunsPageReq extends PageReq {

    @Schema(description = "来源过滤（可空）")
    private String sourceType;
}
