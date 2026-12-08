package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 登录请求契约。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "登录请求")
public class LoginReq extends BaseRequest {

    @NotBlank(message = "用户名必填")
    @Schema(description = "用户名")
    private String username;

    @NotBlank(message = "密码必填")
    @Schema(description = "密码")
    private String password;
}
