package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * OAuth 外部登录请求（前端中转授权码；签名链自动附加 stamp 字段）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "OAuth 外部登录请求")
public class OAuthLoginReq extends BaseRequest {

    @NotBlank(message = "source 必填")
    @Schema(description = "身份源类型（FEISHU/WECOM/DINGTALK）")
    private String source;

    @NotBlank(message = "code 必填")
    @Schema(description = "OAuth 授权码")
    private String code;

    @Schema(description = "回跳地址（可空，缺省取身份源配置）")
    private String redirectUri;
}
