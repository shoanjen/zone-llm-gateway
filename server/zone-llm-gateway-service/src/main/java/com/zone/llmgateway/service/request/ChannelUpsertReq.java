package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.llmgateway.domain.entity.Channel;
import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 渠道创建/更新请求：credentialPlain 明文仅入参（ENCRYPTED），永不落库/回显；更新取 id。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "渠道创建/更新请求")
public class ChannelUpsertReq extends BaseRequest {

    /**
     * 更新时必填
     */
    @Schema(description = "渠道 id（更新必填）")
    private Long id;
    @Schema(description = "渠道编码")
    private String code;
    @Schema(description = "渠道名称")
    private String name;
    @Schema(description = "厂商编码（决定上游适配器）")
    private String provider;
    @Schema(description = "上游 BaseURL")
    private String baseUrl;
    @Schema(description = "上游超时（毫秒）")
    private Integer timeoutMs;
    @Schema(description = "凭据模式（ENV_REF/ENCRYPTED/NONE）")
    private String credentialMode;
    @Schema(description = "凭据引用（ENV_REF 的环境变量名）")
    private String credentialRef;
    /**
     * 仅入参：ENCRYPTED 模式录入的明文凭据（AES-GCM 加密后入 credentialCipher，永不回读/落日志）
     */
    @Schema(description = "明文凭据（仅入参，AES-GCM 加密入库，永不回显）")
    private String credentialPlain;
    @Schema(description = "状态（1 启用 0 停用）")
    private Integer status;
    @Schema(description = "扩展配置 JSON（mock 故障注入等）")
    private String extra;

    public Channel toChannel() {
        Channel c = new Channel();
        c.setCode(code);
        c.setName(name);
        c.setProvider(provider);
        c.setBaseUrl(baseUrl);
        c.setTimeoutMs(timeoutMs);
        c.setCredentialMode(credentialMode);
        c.setCredentialRef(credentialRef);
        c.setStatus(status);
        c.setExtra(extra);
        return c;
    }
}
