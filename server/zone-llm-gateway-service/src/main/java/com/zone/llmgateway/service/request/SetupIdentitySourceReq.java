package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Map;

/**
 * 初始化向导第二步（可选）：配置并启用一个外部身份源（仅零成员窗口可用）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "向导配置身份源请求")
public class SetupIdentitySourceReq extends BaseRequest {

    @NotBlank(message = "type 必填")
    @Schema(description = "身份源类型（FEISHU/WECOM/DINGTALK）")
    private String type;

    @Schema(description = "应用凭据（appKey/appSecret/corpId/agentId）")
    private Map<String, String> credential;

    @Schema(description = "OAuth 回跳地址（前端 /login/callback）")
    private String redirectUri;

    @Schema(description = "跳过连通性测试（无外网环境可先跳过）")
    private Boolean skipTest;
}
