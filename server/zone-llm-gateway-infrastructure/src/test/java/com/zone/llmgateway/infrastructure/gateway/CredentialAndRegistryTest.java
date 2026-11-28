package com.zone.llmgateway.infrastructure.gateway;

import com.zone.llmgateway.common.util.AesGcm;
import com.zone.llmgateway.domain.gateway.LlmUpstream;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 凭据解引用（ENV_REF/ENCRYPTED/NONE/未知）+ 适配器注册表覆盖。
 */
class CredentialAndRegistryTest {

    @Test
    void resolve_none_shouldOkWithNullKey() {
        CredentialResolver.Resolved r = new CredentialResolver().resolve("NONE", null, null);
        assertEquals(CredentialResolver.Status.OK, r.status());
        assertNull(r.apiKey());
    }

    @Test
    void resolve_envRef_shouldReadEnvironmentOrReportMissing() {
        CredentialResolver resolver = new CredentialResolver();
        CredentialResolver.Resolved missing = resolver.resolve("ENV_REF", "DEFINITELY_NOT_SET_ENV_9x", null);
        assertEquals(CredentialResolver.Status.UNCONFIGURED, missing.status());
        assertTrue(missing.reason().contains("DEFINITELY_NOT_SET_ENV_9x"));

        CredentialResolver.Resolved blank = resolver.resolve("ENV_REF", " ", null);
        assertEquals(CredentialResolver.Status.UNCONFIGURED, blank.status());
    }

    @Test
    void resolve_envRef_existingValue_shouldReturnTrimmed() {
        // 用进程一定可见的系统属性不行——ENV 必须真实存在；这里用 PATH 保证命中
        CredentialResolver.Resolved r = new CredentialResolver().resolve("ENV_REF", "PATH", null);
        assertEquals(CredentialResolver.Status.OK, r.status());
        assertTrue(!r.apiKey().isBlank());
    }

    @Test
    void resolve_encrypted_shouldRoundtripAndRejectTamper() {
        CredentialResolver resolver = new CredentialResolver();
        SecretKey key = AesGcm.deriveKey("dev-master-key-llm-gateway"); // 与缺省派生一致
        String cipher = AesGcm.encrypt("PLAIN_KEY_VALUE", key);
        // 无 LLM_GW_MASTER_KEY 环境时用 dev 派生主密钥解密应成功
        CredentialResolver.Resolved ok = resolver.resolve("ENCRYPTED", null, cipher);
        assertEquals(CredentialResolver.Status.OK, ok.status());
        assertEquals("PLAIN_KEY_VALUE", ok.apiKey());

        CredentialResolver.Resolved bad = resolver.resolve("ENCRYPTED", null, "not-base64!!");
        assertEquals(CredentialResolver.Status.UNCONFIGURED, bad.status());
    }

    @Test
    void resolve_unknownMode_shouldUnconfigured() {
        assertEquals(CredentialResolver.Status.UNCONFIGURED,
                new CredentialResolver().resolve("WEIRD", null, null).status());
    }

    @Test
    void registry_shouldRouteByProvider() {
        LlmUpstream a = new ZhipuUpstream();
        LlmUpstream b = new MockUpstream();
        LlmUpstreamRegistry registry = new LlmUpstreamRegistry(List.of(a, b));
        assertEquals(a, registry.get("zhipu").orElseThrow());
        assertEquals(b, registry.get("mock").orElseThrow());
        assertTrue(registry.get("nope").isEmpty());
    }
}
