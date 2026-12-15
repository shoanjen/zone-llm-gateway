package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwRouteDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwApiKeyMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwAppMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwRouteMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwRouteTargetMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 路由按 id 批量查仓储用例（应用页名单装配的支撑面）：IN 条件、实体映射、空入参不触库。
 */
class RouteRepositoryImplPageTest {

    @BeforeAll
    static void warmTableInfo() {
        // LambdaQueryWrapper 列名解析依赖 TableInfo（单测无 Spring 上下文须手动预热）
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), GwRouteDO.class);
    }

    private final GwRouteMapper routeMapper = mock(GwRouteMapper.class);
    private final GwRouteTargetMapper targetMapper = mock(GwRouteTargetMapper.class);
    private final GwAppMapper appMapper = mock(GwAppMapper.class);
    private final GwApiKeyMapper apiKeyMapper = mock(GwApiKeyMapper.class);
    private final RouteRepositoryImpl repository =
            new RouteRepositoryImpl(routeMapper, targetMapper, appMapper, apiKeyMapper);

    @Test
    void findByIds_shouldReturnMappedRoutesWithInClause() {
        GwRouteDO d1 = new GwRouteDO();
        d1.setId(1L);
        d1.setAlias("r-1");
        GwRouteDO d2 = new GwRouteDO();
        d2.setId(2L);
        d2.setAlias("r-2");
        when(routeMapper.selectList(any())).thenReturn(List.of(d1, d2));

        List<Route> routes = repository.findByIds(List.of(1L, 2L));

        assertEquals(List.of("r-1", "r-2"), routes.stream().map(Route::getAlias).toList());
        ArgumentCaptor<Wrapper<GwRouteDO>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(routeMapper).selectList(captor.capture());
        assertTrue(captor.getValue().getSqlSegment().contains("id IN"), "批量 id 条件缺失: " + captor.getValue().getSqlSegment());
    }

    @Test
    void findByIds_emptyIds_shouldNotTouchMapper() {
        assertTrue(repository.findByIds(List.of()).isEmpty());
        verify(routeMapper, never()).selectList(any());
    }
}
