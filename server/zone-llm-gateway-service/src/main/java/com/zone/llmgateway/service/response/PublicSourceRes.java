package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 登录页公开身份源清单（免登录态；仅类型与授权页 URL，不含任何凭据信息）。
 */
@Schema(description = "登录页公开身份源")
public record PublicSourceRes(
        @Schema(description = "类型（FEISHU/WECOM/DINGTALK）") String type,
        @Schema(description = "是否启用") boolean enabled,
        @Schema(description = "授权页 URL（配置不全时为空串，前端不渲染按钮）") String authorizeUrl) {
}
