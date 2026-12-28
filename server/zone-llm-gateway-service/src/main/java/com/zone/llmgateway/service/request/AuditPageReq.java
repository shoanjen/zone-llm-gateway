package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 审计分页请求（批 4 US2，data-model §5）：from/to 缺省=近 7 天；跨度 ≤92 天（超出 BIZ-4001）。
 * LocalDateTime 绑定走 fastjson2 ISO 文本（项目违禁 jackson，不注 @JsonFormat）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "审计分页请求")
public class AuditPageReq extends BaseRequest {

    @Schema(description = "起始时间（含，ISO；缺省=近 7 天）")
    private LocalDateTime from;

    @Schema(description = "截止时间（含，ISO；缺省=现在）")
    private LocalDateTime to;

    @Schema(description = "操作者名精确（含 SYSTEM 作业名）")
    private String actor;

    @Schema(description = "动作精确（create_app/login_fail…）")
    private String action;

    @Schema(description = "资源类型精确（app/api_key/…/auth）")
    private String resourceType;

    @Schema(description = "资源定位精确（app:2）")
    private String resourceId;

    @Schema(description = "结果过滤（OK/FAIL）")
    private String result;

    @Schema(description = "关键词模糊（summary/resource_id/actor_name/code）")
    private String keyword;

    @Min(value = 1, message = "页码 ≥1")
    @Schema(description = "页码")
    private long page = 1;

    @Max(value = 100, message = "每页 ≤100")
    @Schema(description = "页大小（服务端钳 100）")
    private long size = 20;
}
