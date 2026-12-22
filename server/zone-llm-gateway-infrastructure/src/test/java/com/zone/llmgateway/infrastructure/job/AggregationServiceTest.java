package com.zone.llmgateway.infrastructure.job;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.gateway.PlatformAccessQuery;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwUsageStatDayMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 夜间重算开关用例：llm-gateway.platform.enabled 默认关（未接平台的部署不执行不报错），打开才查询平台。
 */
class AggregationServiceTest {

    private final PlatformAccessQuery platformAccessQuery = mock(PlatformAccessQuery.class);
    private final GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);

    @Test
    void disabled_shouldNotTouchPlatform() {
        AggregationService service = new AggregationService(platformAccessQuery, statMapper,
                mock(com.zone.llmgateway.domain.repository.ApiKeyRepository.class), new GatewayProperties());
        service.recomputeYesterdayAndCleanup();
        verifyNoInteractions(platformAccessQuery, statMapper);
    }

    @Test
    void enabled_shouldQueryAndRewrite() {
        GatewayProperties props = new GatewayProperties();
        props.getPlatform().setEnabled(true);
        when(platformAccessQuery.dailyAggregation(any())).thenReturn(List.of());
        AggregationService service = new AggregationService(platformAccessQuery, statMapper,
                mock(com.zone.llmgateway.domain.repository.ApiKeyRepository.class), props);
        service.recomputeYesterdayAndCleanup();
        verify(platformAccessQuery).dailyAggregation(any());
    }
}
