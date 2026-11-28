package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 登录请求契约。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class LoginReq extends BaseRequest {

    @NotBlank(message = "用户名必填")
    private String username;

    @NotBlank(message = "密码必填")
    private String password;
}
