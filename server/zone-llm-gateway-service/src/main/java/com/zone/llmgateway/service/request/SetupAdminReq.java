package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 初始化向导第一步：创建第一个超级管理员（仅零成员窗口可用，BIZ-7007）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "向导创建超管请求")
public class SetupAdminReq extends BaseRequest {

    @NotBlank(message = "username 必填")
    @Size(max = 32, message = "登录账号最长 32 字符")
    @Schema(description = "登录账号")
    private String username;

    @NotBlank(message = "password 必填")
    @Schema(description = "初始密码（8–72 字节）")
    private String password;

    @Schema(description = "姓名（缺省=账号）")
    private String name;
}
