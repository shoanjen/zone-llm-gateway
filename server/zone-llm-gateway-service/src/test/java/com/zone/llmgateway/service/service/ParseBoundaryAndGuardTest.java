package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.service.impl.CodeGenServiceImpl;
import com.zone.llmgateway.service.service.impl.StatsServiceImpl;
import com.zone.llmgateway.service.request.CodeSamplesQuery;
import com.zone.llmgateway.service.request.RangeReq;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.domain.repository.QuotaUsageRepository;
import com.zone.llmgateway.domain.repository.UsageStatRepository;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 边界解析定码 + impl 兜底 guard（规范「边界解析定码」）：
 * 格式非法 → BIZ-4001（禁裸抛落 SYS-9999）；guard 对未预期异常留痕重抛（异常类型不变，不吞）。
 */
class ParseBoundaryAndGuardTest {

    private final AppRepository appRepository = mock(AppRepository.class);
    private final ApiKeyRepository apiKeyRepository = mock(ApiKeyRepository.class);

    @Test
    void codeGen_keyIdNotNumeric_shouldBeBIZ4001() {
        CodeGenService svc = new CodeGenServiceImpl(appRepository, apiKeyRepository, new com.zone.llmgateway.common.config.GatewayProperties());
        CodeSamplesQuery query = new CodeSamplesQuery();
        query.setAppId(1L);
        query.setKeyId("abc");
        when(appRepository.requireById(1L)).thenReturn(null);
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class, () -> svc.samples(query));
        assertEquals("BIZ-4001", ex.getError().getCode());
        assertEquals(true, ex.getMessage().contains("keyId"));
    }

    @Test
    void stats_fromNotISODate_shouldBeBIZ4001() {
        StatsServiceImpl svc = new StatsServiceImpl(mock(UsageStatRepository.class),
                mock(QuotaUsageRepository.class), appRepository, mock(TeamRepository.class), mock(MemberRepository.class), mock(ApiKeyRepository.class), mock(com.zone.llmgateway.domain.repository.ChannelRepository.class));
        RangeReq req = new RangeReq();
        req.setFrom("2026/11/01");
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class, () -> svc.byApp(req));
        assertEquals("BIZ-4001", ex.getError().getCode());
        assertEquals(true, ex.getMessage().contains("from"));
    }

    @Test
    void guard_shouldRethrowUnexpectedExceptionUnchanged() {
        // 未预期异常经 guard 留痕重抛：类型与消息不变（advice 仍按原异常 SYS-9999 兜底）
        when(appRepository.findAll()).thenThrow(new IllegalStateException("db down"));
        StatsServiceImpl svc = new StatsServiceImpl(mock(UsageStatRepository.class),
                mock(QuotaUsageRepository.class), appRepository, mock(TeamRepository.class), mock(MemberRepository.class), mock(ApiKeyRepository.class), mock(com.zone.llmgateway.domain.repository.ChannelRepository.class));
        RangeReq req = new RangeReq();
        req.setFrom("2026-11-01");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> svc.byApp(req));
        assertEquals("db down", ex.getMessage());
    }

    @Test
    void stats_fromValidDate_shouldPassThrough() {
        UsageStatRepository usageStatRepository = mock(UsageStatRepository.class);
        when(usageStatRepository.listByDateRange(any(), any())).thenReturn(java.util.List.of());
        when(appRepository.findAll()).thenReturn(java.util.List.of());
        StatsServiceImpl svc = new StatsServiceImpl(usageStatRepository,
                mock(QuotaUsageRepository.class), appRepository, mock(TeamRepository.class), mock(MemberRepository.class), mock(ApiKeyRepository.class), mock(com.zone.llmgateway.domain.repository.ChannelRepository.class));
        RangeReq req = new RangeReq();
        req.setFrom("2026-11-01");
        req.setTo("2026-11-28");
        assertEquals(0, svc.byApp(req).size());
    }
}
