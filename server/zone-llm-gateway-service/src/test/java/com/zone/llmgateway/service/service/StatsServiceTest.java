package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.entity.UsageStatDay;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.domain.repository.QuotaUsageRepository;
import com.zone.llmgateway.domain.repository.UsageStatRepository;
import com.zone.llmgateway.service.request.RangeReq;
import com.zone.llmgateway.service.response.GroupRowRes;
import com.zone.llmgateway.service.service.impl.StatsServiceImpl;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 统计报表分组口径：按渠道分组不含「无渠道」的失败行。
 */
class StatsServiceTest {

    @Test
    void byChannel_shouldExcludeRowsWithoutChannel() {
        UsageStatRepository repo = mock(UsageStatRepository.class);
        when(repo.listByDateRange(any(), any())).thenReturn(List.of(
                statDay(1L, 4, 4), statDay(0L, 2, 0)));
        StatsService stats = new StatsServiceImpl(repo, mock(QuotaUsageRepository.class), mock(AppRepository.class), mock(TeamRepository.class), mock(MemberRepository.class), mock(ApiKeyRepository.class), mock(com.zone.llmgateway.domain.repository.ChannelRepository.class));
        List<GroupRowRes> rows = stats.byChannel(new RangeReq());
        assertEquals(1, rows.size());
        assertEquals(4, rows.get(0).requests());
    }

    @Test
    void byChannel_shouldStillRejectMalformedDate() {
        StatsService stats = new StatsServiceImpl(mock(UsageStatRepository.class),
                mock(QuotaUsageRepository.class), mock(AppRepository.class), mock(TeamRepository.class), mock(MemberRepository.class), mock(ApiKeyRepository.class), mock(com.zone.llmgateway.domain.repository.ChannelRepository.class));
        RangeReq req = new RangeReq();
        req.setFrom("2026-13-99");
        org.junit.jupiter.api.Assertions.assertThrows(
                com.zone.middleware.common.exception.ZoneBusinessException.class, () -> stats.byChannel(req));
    }

    private static UsageStatDay statDay(long channelId, int requests, int success) {
        UsageStatDay row = new UsageStatDay();
        row.setStatDate(LocalDate.now());
        row.setAppId(1L);
        row.setAlias("a");
        row.setChannelId(channelId);
        row.setRequestCount(requests);
        row.setSuccessCount(success);
        row.setLatencyAvgMs(10);
        return row;
    }
}
