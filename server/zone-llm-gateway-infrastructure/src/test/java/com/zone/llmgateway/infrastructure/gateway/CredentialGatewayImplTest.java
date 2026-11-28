package com.zone.llmgateway.infrastructure.gateway;

import com.zone.llmgateway.common.util.ApiKeyManager;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.gateway.CredentialGateway;
import com.zone.llmgateway.domain.repository.GatewayConfigRepository;
import com.zone.llmgateway.domain.valueobject.ConfigSnapshot;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwApiKeyDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwApiKeyMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 凭据校验实现（spec data-plane R4 实现面）：哈希校验/状态/过期/应用缺失 → empty（防枚举）。
 */
class CredentialGatewayImplTest {

    private final GwApiKeyMapper keyMapper = mock(GwApiKeyMapper.class);
    private final GatewayConfigRepository configRepository = mock(GatewayConfigRepository.class);
    private final CredentialGatewayImpl impl = new CredentialGatewayImpl(keyMapper, configRepository);

    private GwApiKeyDO key(String plaintext, int status, LocalDateTime expire) {
        GwApiKeyDO k = new GwApiKeyDO();
        k.setId(9L);
        k.setAppId(1L);
        k.setKeyPrefix(plaintext.substring(0, 12) + plaintext.substring(plaintext.length() - 4));
        k.setSalt("s1234567890123456");
        k.setKeyHash(ApiKeyManager.hash("s1234567890123456", plaintext));
        k.setStatus(status);
        k.setExpireAt(expire);
        return k;
    }

    private App app(int status) {
        App a = new App();
        a.setId(1L);
        a.setAppCode("it");
        a.setStatus(status);
        return a;
    }

    private ConfigSnapshot snapshotWith(App app) {
        return new ConfigSnapshot(Map.of(), Map.of(), Map.of(), Map.of(),
                app == null ? Map.of() : Map.of(1L, app), Map.of(), List.of());
    }

    @Test
    void validKey_shouldReturnCredentialView() {
        String plaintext = ApiKeyManager.generate();
        when(keyMapper.selectList(any())).thenReturn(List.of(key(plaintext, 1, null)));
        when(configRepository.snapshot()).thenReturn(snapshotWith(app(1)));
        Optional<CredentialGateway.CredentialView> view = impl.lookup(plaintext);
        assertTrue(view.isPresent());
        assertEquals("it", view.get().app().getAppCode());
        assertEquals(9L, view.get().apiKey().getId());
    }

    @Test
    void disabledOrExpiredOrMissingApp_shouldReturnEmpty() {
        String plaintext = ApiKeyManager.generate();
        when(keyMapper.selectList(any())).thenReturn(List.of(key(plaintext, 0, null)));
        when(configRepository.snapshot()).thenReturn(snapshotWith(app(1)));
        assertTrue(impl.lookup(plaintext).isEmpty(), "停用密钥 → empty");

        when(keyMapper.selectList(any())).thenReturn(List.of(key(plaintext, 1, LocalDateTime.now().minusHours(1))));
        assertTrue(impl.lookup(plaintext).isEmpty(), "过期密钥 → empty");

        when(keyMapper.selectList(any())).thenReturn(List.of(key(plaintext, 1, null)));
        when(configRepository.snapshot()).thenReturn(snapshotWith(null));
        assertTrue(impl.lookup(plaintext).isEmpty(), "应用缺失 → empty");
    }

    @Test
    void tooShortKey_shouldReturnEmptyNotThrow() {
        // 过短 key 取不到 12 位前缀索引：按无效密钥处理（防枚举 R4），绝不抛 StringIndexOutOfBoundsException → 500
        assertTrue(impl.lookup("sk-llm-demo").isEmpty(), "11 字符 key → empty");
        assertTrue(impl.lookup("").isEmpty(), "空 key → empty");
        assertTrue(impl.lookup(null).isEmpty(), "null key → empty");
    }
}
