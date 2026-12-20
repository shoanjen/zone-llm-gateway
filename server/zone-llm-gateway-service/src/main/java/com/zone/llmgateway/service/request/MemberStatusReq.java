package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 成员启停请求（停用级联停密钥+吊销会话；启用不恢复密钥）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "成员启停请求")
public class MemberStatusReq extends BaseRequest {

    @NotNull(message = "id 必填")
    @Schema(description = "成员 id")
    private Long id;

    @NotNull(message = "status 必填")
    @Schema(description = "目标状态（1 启用 0 停用）")
    private Integer status;

    public MemberStatusReq() {
    }

    public MemberStatusReq(Long id, Integer status) {
        this.id = id;
        this.status = status;
    }
}
