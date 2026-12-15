package com.zone.llmgateway.service.service;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.service.request.AppUpsertReq;
import com.zone.llmgateway.service.service.impl.PlaygroundSeedAppServiceImpl;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Playground 虚拟应用基础种子测试：缺失即经应用服务补建（限额留空=不限额/默认限流），已存在跳过。
 */
class PlaygroundSeedAppServiceTest {

    private final AppAdminService appAdminService = mock(AppAdminService.class);
    private final AppRepository appRepository = mock(AppRepository.class);
    private final PlaygroundSeedAppService service =
            new PlaygroundSeedAppServiceImpl(appAdminService, appRepository, new GatewayProperties());

    @Test
    void missingApp_shouldCreateViaAdminService() {
        when(appRepository.existsByAppCode("playground")).thenReturn(false);
        assertTrue(service.ensurePlaygroundApp());
        ArgumentCaptor<AppUpsertReq> cap = ArgumentCaptor.forClass(AppUpsertReq.class);
        verify(appAdminService).create(cap.capture());
        assertEquals("playground", cap.getValue().getAppCode());
        assertEquals("Playground 调试台", cap.getValue().getName());
        assertEquals(Integer.valueOf(1), cap.getValue().getStatus());
        assertNull(cap.getValue().getQpmLimit());
        assertNull(cap.getValue().getConcurrencyLimit());
        assertNull(cap.getValue().getDailyTokenQuota());
        assertNull(cap.getValue().getMonthlyTokenQuota());
    }

    @Test
    void existingApp_shouldSkip() {
        when(appRepository.existsByAppCode("playground")).thenReturn(true);
        assertFalse(service.ensurePlaygroundApp());
        verify(appAdminService, never()).create(any());
    }
}
