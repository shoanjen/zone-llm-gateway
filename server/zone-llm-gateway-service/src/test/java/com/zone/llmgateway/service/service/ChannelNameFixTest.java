package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Channel;
import com.zone.llmgateway.domain.entity.UsageStatDay;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.ChannelRepository;
import com.zone.llmgateway.domain.repository.QuotaUsageRepository;
import com.zone.llmgateway.domain.repository.UsageStatRepository;
import com.zone.llmgateway.service.request.RangeReq;
import com.zone.llmgateway.service.response.GroupRowRes;
import com.zone.llmgateway.service.service.impl.StatsServiceImpl;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 批 3a US5（批 0 遗留①）：渠道维度恒显示渠道自身名称——渠道 id 与某应用 id 相同不得错换应用名。
 */
class ChannelNameFixTest {

    private UsageStatDay row(Long channelId, Long appId) {
        UsageStatDay r = new UsageStatDay();
        r.setStatDate(LocalDate.now());
        r.setAppId(appId);
        r.setAlias("glm-4.1");
        r.setChannelId(channelId);
        r.setKeyId(1L);
        r.setOwnerMemberId(1L);
        r.setRequestCount(2);
        r.setSuccessCount(2);
        r.setTotalTokens(20L);
        r.setCost(BigDecimal.ONE);
        return r;
    }

    @Test
    @SuppressWarnings("unchecked")
    void byChannel_idCollidingWithAppId_showsChannelName() {
        UsageStatRepository usageStats = mock(UsageStatRepository.class);
        AppRepository apps = mock(AppRepository.class);
        ChannelRepository channels = mock(ChannelRepository.class);
        when(usageStats.listByDateRange(any(), any())).thenReturn(List.of(row(1L, 1L), row(0L, 1L)));
        App a = new App();
        a.setId(1L);
        a.setName("Playground 调试台");
        when(apps.findAll()).thenReturn(List.of(a));
        Channel c = new Channel();
        c.setId(1L);
        c.setName("智谱主渠道");
        c.setCode("zhipu-01");
        when(channels.findAll()).thenReturn(List.of(c));
        StatsServiceImpl svc = new StatsServiceImpl(usageStats, mock(QuotaUsageRepository.class), apps,
                mock(com.zone.llmgateway.domain.repository.TeamRepository.class),
                mock(com.zone.llmgateway.domain.repository.MemberRepository.class),
                mock(com.zone.llmgateway.domain.repository.ApiKeyRepository.class), channels);

        List<GroupRowRes> rows = svc.byChannel(new RangeReq());
        assertEquals(List.of("智谱主渠道"), rows.stream().map(GroupRowRes::key).toList());
    }

    @Test
    @SuppressWarnings("unchecked")
    void byApp_dimension_stillResolvesAppNames() {
        UsageStatRepository usageStats = mock(UsageStatRepository.class);
        AppRepository apps = mock(AppRepository.class);
        when(usageStats.listByDateRange(any(), any())).thenReturn(List.of(row(2L, 1L)));
        App a = new App();
        a.setId(1L);
        a.setName("演示应用");
        when(apps.findAll()).thenReturn(List.of(a));
        StatsServiceImpl svc = new StatsServiceImpl(usageStats, mock(QuotaUsageRepository.class), apps,
                mock(com.zone.llmgateway.domain.repository.TeamRepository.class),
                mock(com.zone.llmgateway.domain.repository.MemberRepository.class),
                mock(com.zone.llmgateway.domain.repository.ApiKeyRepository.class),
                mock(ChannelRepository.class));
        List<GroupRowRes> rows = svc.byApp(new RangeReq());
        assertEquals(List.of("演示应用"), rows.stream().map(GroupRowRes::key).toList());
    }
}
