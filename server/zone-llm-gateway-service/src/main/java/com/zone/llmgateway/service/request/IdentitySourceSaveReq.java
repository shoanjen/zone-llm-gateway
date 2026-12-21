package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Map;

/**
 * 身份源保存请求（upsert by type；credential 传空保持现值）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "身份源保存请求")
public class IdentitySourceSaveReq extends BaseRequest {

    @NotBlank(message = "type 必填")
    @Schema(description = "身份源类型（FEISHU/WECOM/DINGTALK）")
    private String type;

    @Schema(description = "应用凭据（appKey/appSecret/corpId/agentId；null=保持现值）")
    private Map<String, String> credential;

    @Schema(description = "OAuth 回跳地址")
    private String redirectUri;

    @Schema(description = "自动同步间隔（分钟，0=不自动）")
    private Integer syncIntervalMinutes;

    @Schema(description = "是否启用")
    private Boolean enabled;

    @Schema(description = "保存时是否跳过连通性测试")
    private Boolean skipTest;
}
