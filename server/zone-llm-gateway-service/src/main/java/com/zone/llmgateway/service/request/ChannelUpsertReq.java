package com.zone.llmgateway.service.request;

import com.zone.llmgateway.domain.entity.Channel;
import com.zone.middleware.common.request.BaseRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 渠道创建/更新请求：credentialPlain 明文仅入参（ENCRYPTED），永不落库/回显；更新取 id。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ChannelUpsertReq extends BaseRequest {

    /**
     * 更新时必填
     */
    private Long id;
    private String code;
    private String name;
    private String provider;
    private String baseUrl;
    private Integer timeoutMs;
    private String credentialMode;
    private String credentialRef;
    /**
     * 仅入参：ENCRYPTED 模式录入的明文凭据（AES-GCM 加密后入 credentialCipher，永不回读/落日志）
     */
    private String credentialPlain;
    private Integer status;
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
