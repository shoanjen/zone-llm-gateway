package com.zone.llmgateway.infrastructure.gateway;

import com.zone.llmgateway.domain.gateway.ChannelCredentialResolver;
import org.springframework.stereotype.Component;

/**
 * 渠道凭据解析实现：委托既有 CredentialResolver（ENV_REF/ENCRYPTED/PLAIN 口径不变）。
 */
@Component
public class ChannelCredentialResolverImpl implements ChannelCredentialResolver {

    private final CredentialResolver delegate;

    public ChannelCredentialResolverImpl(CredentialResolver delegate) {
        this.delegate = delegate;
    }

    @Override
    public Resolved resolve(String credentialMode, String credentialRef, String credentialCipher) {
        CredentialResolver.Resolved r = delegate.resolve(credentialMode, credentialRef, credentialCipher);
        return r.status() == CredentialResolver.Status.OK
                ? Resolved.ok(r.apiKey())
                : Resolved.fail(r.reason());
    }
}
