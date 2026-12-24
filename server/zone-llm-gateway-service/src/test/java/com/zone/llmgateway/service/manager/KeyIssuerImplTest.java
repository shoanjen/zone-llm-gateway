package com.zone.llmgateway.service.manager;

import com.zone.llmgateway.common.error.GatewayBizError;
import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.domain.repository.RouteRepository;
import com.zone.llmgateway.service.converter.ApiKeyConverter;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 批 3b D10：签发核心单一路径——掩码派生/限额校验/路由启用守卫/归属透传/明文一次性回执。
 */
class KeyIssuerImplTest {

    private final ApiKeyRepository keys = mock(ApiKeyRepository.class);
    private final RouteRepository routes = mock(RouteRepository.class);
    private KeyIssuerImpl issuer;

    @BeforeEach
    void setUp() {
        issuer = new KeyIssuerImpl(keys, routes, new ApiKeyConverter());
    }

    @Test
    void issue_shouldDerivePrefixAndPersistWithAttribution() {
        var out = issuer.issue(2L, "ci-bot", null, null, null, 10, 2, 500000L, 7L, 7L, "approval:11");
        ArgumentCaptor<ApiKey> cap = ArgumentCaptor.forClass(ApiKey.class);
        verify(keys).save(cap.capture());
        ApiKey saved = cap.getValue();
        assertEquals("ci-bot", saved.getName());
        assertEquals(7L, saved.getOwnerMemberId());
        assertEquals("approval:11", saved.getCreatedBy());
        assertEquals(10, saved.getQpmLimit());
        assertTrue(out.plaintext().startsWith("sk-llm-"));
        assertEquals(saved.getKeyPrefix(), out.plaintext().substring(0, 12) + out.plaintext().substring(out.plaintext().length() - 4));
    }

    @Test
    void issue_disabledRoute_rejected() {
        Route r = new Route();
        r.setId(3L);
        r.setStatus(0);
        when(routes.requireById(3L)).thenReturn(r);
        ZoneBusinessException e = assertThrows(ZoneBusinessException.class,
                () -> issuer.issue(2L, "x", null, 3L, null, null, null, null, 7L, 7L, "portal:7"));
        assertEquals(GatewayBizError.ROUTE_NOT_FOUND.getCode(), e.getError().getCode());
    }

    @Test
    void issue_invalidLimit_rejected7009() {
        ZoneBusinessException e = assertThrows(ZoneBusinessException.class,
                () -> issuer.issue(2L, "x", null, null, null, 0, null, null, 7L, 7L, "p"));
        assertEquals("BIZ-7009", e.getError().getCode());
    }

    @Test
    void issue_ownerOver64_rejected() {
        assertThrows(ZoneBusinessException.class,
                () -> issuer.issue(2L, "x", "o".repeat(65), null, null, null, null, null, 7L, 7L, "p"));
    }
}
