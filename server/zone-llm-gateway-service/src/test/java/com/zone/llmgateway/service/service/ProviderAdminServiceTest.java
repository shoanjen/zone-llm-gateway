package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.entity.Provider;
import com.zone.llmgateway.domain.gateway.EnvCredentialStore;
import com.zone.llmgateway.domain.gateway.UpstreamRegistry;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.repository.ProviderRepository;
import com.zone.llmgateway.service.manager.AuditContext;
import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.ProviderPageReq;
import com.zone.llmgateway.service.request.ProviderReq;
import com.zone.llmgateway.service.service.impl.ProviderAdminServiceImpl;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 厂商管理用例：列表/创建/重复拒绝/非法 adapter/引用保护/code 格式（D8）/apiKey 直写与不回显（D7）。
 */
class ProviderAdminServiceTest {

    private final ProviderRepository providerRepository = mock(ProviderRepository.class);
    private final UpstreamRegistry upstreamRegistry = mock(UpstreamRegistry.class);
    private final EnvCredentialStore envStore = mock(EnvCredentialStore.class);
    private final ProviderAdminService svc = new ProviderAdminServiceImpl(providerRepository,
            upstreamRegistry, new com.zone.llmgateway.service.converter.ProviderConverter(),
            envStore, mock(AuditContext.class),
            mock(org.springframework.context.ApplicationEventPublisher.class));

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        when(upstreamRegistry.keys()).thenReturn(java.util.Set.of("zhipu", "mock"));
    }

    private ProviderReq request(String code) {
        ProviderReq req = new ProviderReq();
        req.setCode(code);
        req.setDisplayName("厂商 " + code);
        req.setAdapter("zhipu");
        return req;
    }

    @Test
    void page_shouldReturnPagedProviders() {
        Provider a = new Provider();
        a.setCode("a");
        Provider b = new Provider();
        b.setCode("b");
        ProviderPageReq pq = new ProviderPageReq();
        when(providerRepository.page(new PageQuery(pq.getPage(), pq.getSize(), pq.getKeyword()))).thenReturn(new PageResult<>(List.of(a, b), 2));
        var result = svc.page(pq);
        assertEquals(2L, result.total());
        assertEquals("a", result.records().get(0).code());
    }

    @Test
    void create_shouldInsertWithDefaultStatus() {
        when(providerRepository.existsByCode(any())).thenReturn(false);
        var p = svc.create(request("moonshot"));
        assertEquals(1, p.status(), "status 缺省 1");
        org.mockito.ArgumentCaptor<Provider> captor = org.mockito.ArgumentCaptor.forClass(Provider.class);
        org.mockito.Mockito.verify(providerRepository).save(captor.capture());
        assertEquals(1, captor.getValue().getStatus());
    }

    @Test
    void create_mixedCaseAndMaxLengthCode_shouldPass() {
        when(providerRepository.existsByCode(any())).thenReturn(false);
        assertTrue(svc.create(request("MoonShot-V2")) != null);
        assertTrue(svc.create(request("A1_b2C3_d4E5_f6G")) != null, "恰 16 位应通过");
    }

    @Test
    void create_tooLongOrIllegalCode_shouldReject() {
        assertThrows(ZoneBusinessException.class, () -> svc.create(request("A1_b2C3_d4E5_f6G7")), "17 位超长");
        assertThrows(ZoneBusinessException.class, () -> svc.create(request("mo onshot")));
    }

    @Test
    void create_duplicateCode_shouldReject() {
        when(providerRepository.existsByCode("zhipu")).thenReturn(true);
        assertThrows(ZoneBusinessException.class, () -> svc.create(request("zhipu")));
    }

    @Test
    void create_unknownAdapter_shouldReject() {
        when(upstreamRegistry.keys()).thenReturn(Set.of("zhipu", "mock"));
        ProviderReq req = request("newp");
        req.setAdapter("nope");
        when(providerRepository.existsByCode(any())).thenReturn(false);
        assertThrows(ZoneBusinessException.class, () -> svc.create(req));
    }

    @Test
    void delete_referencedByChannel_shouldReject() {
        Provider old = new Provider();
        old.setId(1L);
        old.setCode("zhipu");
        when(providerRepository.requireById(1L)).thenReturn(old);
        when(providerRepository.countChannelRefs("zhipu")).thenReturn(2L);
        IdReq del = new IdReq();
        del.setId(1L);
        assertThrows(ZoneBusinessException.class, () -> svc.delete(del));
        verify(providerRepository, never()).deleteById(1L);
    }

    @Test
    void update_withApiKey_shouldWriteEnvAndInvalidate() {
        Provider old = new Provider();
        old.setId(1L);
        old.setCode("zhipu");
        old.setDisplayName("智谱");
        old.setAdapter("zhipu");
        old.setEnvKey("ZHIPU_API_KEY");
        old.setStatus(1);
        when(providerRepository.requireById(1L)).thenReturn(old);
        when(providerRepository.existsByCode(any())).thenReturn(false);
        ProviderReq req = request("zhipu");
        req.setId(1L);
        req.setApiKey("sk-new-secret");
        svc.update(req);
        verify(envStore).write(eq("ZHIPU_API_KEY"), eq("sk-new-secret"));
        verify(envStore).invalidateEnvFileCache();
        // apiKey 不落库：patch 实体无 apiKey 字段（ProviderReq 不映射实体）
    }
}
