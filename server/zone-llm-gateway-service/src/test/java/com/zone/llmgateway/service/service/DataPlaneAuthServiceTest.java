package com.zone.llmgateway.service.service;

import com.zone.llmgateway.common.util.ApiKeyManager;
import com.zone.llmgateway.domain.GatewayErrorCode;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.gateway.CredentialGateway;
import com.zone.llmgateway.domain.valueobject.PipelineContext;
import com.zone.llmgateway.service.request.DataPlaneAuthCmd;
import com.zone.llmgateway.service.service.impl.DataPlaneAuthServiceImpl;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 数据面鉴权应用服务（spec data-plane R4 单元面）：哈希校验/状态/过期/应用禁用/trace 归因。
 */
class DataPlaneAuthServiceTest {

    private final CredentialGateway credentialGateway = mock(CredentialGateway.class);
    private final DataPlaneAuthService chain = new DataPlaneAuthServiceImpl(credentialGateway);

    private CredentialGateway.CredentialView credential(String plaintext, int keyStatus,
                                                        LocalDateTime expire, int appStatus) {
        ApiKey k = new ApiKey();
        k.setId(9L);
        k.setAppId(1L);
        k.setKeyPrefix(plaintext.substring(0, 12) + plaintext.substring(plaintext.length() - 4));
        k.setSalt("s1234567890123456");
        k.setKeyHash(ApiKeyManager.hash("s1234567890123456", plaintext));
        k.setStatus(keyStatus);
        k.setExpireAt(expire);
        App app = new App();
        app.setId(1L);
        app.setAppCode("it");
        app.setStatus(appStatus);
        return new CredentialGateway.CredentialView(app, k);
    }

    @Test
    void validKey_shouldAuthenticate() {
        String plaintext = ApiKeyManager.generate();
        when(credentialGateway.lookup(any())).thenReturn(
                Optional.of(credential(plaintext, 1, null, 1)));
        PipelineContext ctx = chain.authenticate(new DataPlaneAuthCmd(plaintext, "127.0.0.1", "alias", "/v1/chat/completions"));
        assertEquals("it", ctx.getApp().getAppCode());
        assertEquals("alias", ctx.getAlias());
        assertEquals(9L, ctx.getApiKeyId());
    }

    @Test
    void authenticatedContextCarriesOwnerMemberSnapshot() {
        String plaintext = ApiKeyManager.generate();
        CredentialGateway.CredentialView cv = credential(plaintext, 1, null, 1);
        cv.apiKey().setOwnerMemberId(7L);
        when(credentialGateway.lookup(any())).thenReturn(Optional.of(cv));
        PipelineContext ctx = chain.authenticate(new DataPlaneAuthCmd(plaintext, "127.0.0.1", "alias", "/v1/chat/completions"));
        assertEquals(7L, ctx.getOwnerMemberId());
    }

    @Test
    void invalidMissingOrDisabled_shouldThrow401WithTrace() {
        String trace = assert401(null);
        assertNotNull(trace);
        assert401("not-a-key");
        assert401(ApiKeyManager.generate()); // 无匹配（lookup → empty）
        // 密钥停用/过期 → lookup 返回 empty（规则在实体+实现层，见 CredentialGatewayImplTest）
    }

    private String assert401(String bearer) {
        GatewayException e = assertThrows(GatewayException.class,
                () -> chain.authenticate(new DataPlaneAuthCmd(bearer, "127.0.0.1", "alias", "/v1/chat/completions")));
        assertEquals(GatewayErrorCode.INVALID_API_KEY, e.getErrorCode());
        assertNotNull(e.getTraceId());
        return e.getTraceId();
    }

    @Test
    void disabledApp_shouldThrow403() {
        String plaintext = ApiKeyManager.generate();
        when(credentialGateway.lookup(any())).thenReturn(
                Optional.of(credential(plaintext, 1, null, 0)));
        GatewayException e = assertThrows(GatewayException.class,
                () -> chain.authenticate(new DataPlaneAuthCmd(plaintext, "127.0.0.1", "alias", "/v1/chat/completions")));
        assertEquals(GatewayErrorCode.APP_DISABLED, e.getErrorCode());
    }

    private void assertNotNull(Object o) {
        if (o == null) throw new AssertionError("不应为 null");
    }
}
