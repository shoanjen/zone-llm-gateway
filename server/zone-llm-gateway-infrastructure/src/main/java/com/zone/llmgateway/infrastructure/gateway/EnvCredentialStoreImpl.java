package com.zone.llmgateway.infrastructure.gateway;

import com.zone.llmgateway.domain.gateway.EnvCredentialStore;
import org.springframework.stereotype.Component;

/**
 * 根 .env 凭据存储实现：委托 RootEnvWriter 与 CredentialResolver 缓存失效。
 */
@Component
public class EnvCredentialStoreImpl implements EnvCredentialStore {

    private final RootEnvWriter rootEnvWriter;
    private final CredentialResolver credentialResolver;

    public EnvCredentialStoreImpl(RootEnvWriter rootEnvWriter, CredentialResolver credentialResolver) {
        this.rootEnvWriter = rootEnvWriter;
        this.credentialResolver = credentialResolver;
    }

    @Override
    public void write(String envKey, String plaintext) {
        rootEnvWriter.write(envKey, plaintext);
    }

    @Override
    public void invalidateEnvFileCache() {
        credentialResolver.invalidateEnvFileCache();
    }
}
