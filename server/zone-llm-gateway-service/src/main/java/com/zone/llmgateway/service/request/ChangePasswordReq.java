package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 本人改密请求（校验原密码；改后吊销本人全部其他会话）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "本人改密请求")
public class ChangePasswordReq extends BaseRequest {

    @NotBlank(message = "原密码必填")
    @Schema(description = "原密码")
    private String oldPassword;

    @NotBlank(message = "新密码必填")
    @Schema(description = "新密码（8–72 字节）")
    private String newPassword;

    public ChangePasswordReq() {
    }

    public ChangePasswordReq(String oldPassword, String newPassword) {
        this.oldPassword = oldPassword;
        this.newPassword = newPassword;
    }
}
