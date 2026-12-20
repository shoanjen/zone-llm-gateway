package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 手动绑定外部登录身份请求（(source, externalId) 被其他成员占用则冲突）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "绑定登录身份请求")
public class BindIdentityReq extends BaseRequest {

    @NotNull(message = "memberId 必填")
    @Schema(description = "成员 id")
    private Long memberId;

    @NotBlank(message = "source 必填")
    @Schema(description = "外部身份源（FEISHU/WECOM/DINGTALK）")
    private String source;

    @NotBlank(message = "externalId 必填")
    @Schema(description = "外部用户稳定 id")
    private String externalId;

    @Schema(description = "外部侧姓名快照")
    private String displayName;
}
