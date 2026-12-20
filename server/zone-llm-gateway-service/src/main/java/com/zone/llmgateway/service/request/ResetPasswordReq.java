package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 重置密码请求（newPassword 缺省=服务端生成随机口令，明文一次性返回；重置后吊销该成员全部会话）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "重置密码请求")
public class ResetPasswordReq extends BaseRequest {

    @NotNull(message = "id 必填")
    @Schema(description = "成员 id")
    private Long id;

    @Schema(description = "新密码（缺省=自动生成）")
    private String newPassword;

    public ResetPasswordReq() {
    }

    public ResetPasswordReq(Long id, String newPassword) {
        this.id = id;
        this.newPassword = newPassword;
    }
}
