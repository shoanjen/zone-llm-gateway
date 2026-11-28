package com.zone.llmgateway.infrastructure.config;

import com.zone.llmgateway.common.config.GatewayProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * NacosCorsPolicyHolder 兜底语义单测（规格 config-center）：
 * 初值=本地兜底键；有效载荷替换；空/坏 JSON/空列表一律保持现值。
 * （连接级 fail-safe 由 4.4 停容器实证覆盖，此处不依赖真实 Nacos。）
 */
class NacosCorsPolicyHolderTest {

    private static final List<String> DEFAULTS = List.of(
            "http://localhost:5209", "http://127.0.0.1:5209",
            "http://localhost:5210", "http://127.0.0.1:5210");

    private NacosCorsPolicyHolder newHolderWithoutNacos() {
        return new NacosCorsPolicyHolder(new GatewayProperties(), "", "", "");
    }

    @Test
    void subscribeWithoutNacosFallsBackToLocalDefaults() {
        NacosCorsPolicyHolder holder = newHolderWithoutNacos();
        holder.subscribe();
        assertEquals(DEFAULTS, holder.allowedOrigins());
    }

    @Test
    void applyValidPayloadReplacesWhitelist() {
        NacosCorsPolicyHolder holder = newHolderWithoutNacos();
        holder.subscribe();
        holder.apply("{\"cors\":{\"allowedOrigins\":[\"http://a.example.com\",\"http://b.example.com\"]}}");
        assertEquals(List.of("http://a.example.com", "http://b.example.com"), holder.allowedOrigins());
    }

    @Test
    void applyBlankPayloadKeepsCurrent() {
        NacosCorsPolicyHolder holder = newHolderWithoutNacos();
        holder.subscribe();
        holder.apply("   ");
        assertEquals(DEFAULTS, holder.allowedOrigins());
        holder.apply(null);
        assertEquals(DEFAULTS, holder.allowedOrigins());
    }

    @Test
    void applyMalformedJsonKeepsCurrent() {
        NacosCorsPolicyHolder holder = newHolderWithoutNacos();
        holder.subscribe();
        holder.apply("not-a-json{{{");
        assertEquals(DEFAULTS, holder.allowedOrigins());
    }

    @Test
    void applyMissingOrEmptyOriginsKeepsCurrent() {
        NacosCorsPolicyHolder holder = newHolderWithoutNacos();
        holder.subscribe();
        holder.apply("{\"other\":{\"key\":1}}");
        assertEquals(DEFAULTS, holder.allowedOrigins());
        holder.apply("{\"cors\":{\"allowedOrigins\":[]}}");
        assertEquals(DEFAULTS, holder.allowedOrigins());
    }

    @Test
    void applyBlankEntriesCleanedOutKeepsCurrentWhenEmpty() {
        NacosCorsPolicyHolder holder = newHolderWithoutNacos();
        holder.subscribe();
        holder.apply("{\"cors\":{\"allowedOrigins\":[\"  \", \"\"]}}");
        assertEquals(DEFAULTS, holder.allowedOrigins());
    }

    @Test
    void applyTrimsAndSkipsBlankEntries() {
        NacosCorsPolicyHolder holder = newHolderWithoutNacos();
        holder.subscribe();
        holder.apply("{\"cors\":{\"allowedOrigins\":[\" http://a.example.com \", \"\"]}}");
        assertEquals(List.of("http://a.example.com"), holder.allowedOrigins());
    }

    @Test
    void allowedOriginsIsImmutableView() {
        NacosCorsPolicyHolder holder = newHolderWithoutNacos();
        holder.subscribe();
        assertThrows(UnsupportedOperationException.class,
                () -> holder.allowedOrigins().add("http://evil.example.com"));
    }

    @Test
    void constantsMatchNacosConvention() {
        assertEquals("zone-llm-gateway.json", NacosCorsPolicyHolder.DATA_ID);
        assertEquals("ZONE_LLM_GATEWAY", NacosCorsPolicyHolder.GROUP);
        assertTrue(DEFAULTS.stream().allMatch(o -> o.startsWith("http://")));
    }
}
