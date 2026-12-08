package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zone.llmgateway.domain.repository.ModelRepository;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwModelDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwModelMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

/**
 * 模型分页与计数仓储用例（models/page 契约面）：keyword trim/LIKE、capability 精确 eq、size 钳制 200、计数分组。
 */
class ModelRepositoryImplPageTest {

    @BeforeAll
    static void warmTableInfo() {
        // LambdaQueryWrapper 列名解析依赖 TableInfo（单测无 Spring 上下文须手动预热）
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), GwModelDO.class);
    }

    private final GwModelMapper mapper = mock(GwModelMapper.class);
    private final ModelRepositoryImpl repo = new ModelRepositoryImpl(mapper);

    @Test
    void pageByChannel_shouldTrimKeywordAndBuildConditions() {
        when(mapper.selectPage(any(), any())).thenReturn(new Page<>());
        PageResult<com.zone.llmgateway.domain.entity.Model> out =
                repo.pageByChannel(new ModelRepository.ModelPageQuery(5L, 1, 20, "  glm  ", "chat"));
        assertNotNull(out);
        org.mockito.ArgumentCaptor<Wrapper<GwModelDO>> captor =
                org.mockito.ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper).selectPage(any(), captor.capture());
        String sql = captor.getValue().getSqlSegment();
        assertTrue(sql.contains("channel_id ="), "渠道条件缺失: " + sql);
        assertTrue(sql.contains("model_name LIKE"), "keyword 模型名模糊缺失: " + sql);
        assertTrue(sql.contains("capability ="), "能力精确匹配缺失: " + sql);
    }

    @Test
    void pageByChannel_nullKeyword_noLike_andUnknownCapabilityStillEq() {
        // keyword=null：SQL 无 LIKE 段
        when(mapper.selectPage(any(), any())).thenReturn(new Page<>());
        repo.pageByChannel(new ModelRepository.ModelPageQuery(5L, 1, 20, null, null));
        org.mockito.ArgumentCaptor<Wrapper<GwModelDO>> c1 =
                org.mockito.ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper).selectPage(any(), c1.capture());
        assertFalse(c1.getValue().getSqlSegment().contains("LIKE"), "null keyword 不应产生 LIKE: " + c1.getValue().getSqlSegment());
        // 未知 capability（audio）：仍精确 eq，不抛异常
        org.mockito.Mockito.reset(mapper);
        when(mapper.selectPage(any(), any())).thenReturn(new Page<>());
        assertDoesNotThrow(() -> repo.pageByChannel(new ModelRepository.ModelPageQuery(5L, 1, 20, null, "audio")));
        org.mockito.ArgumentCaptor<Wrapper<GwModelDO>> c2 =
                org.mockito.ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper).selectPage(any(), c2.capture());
        assertTrue(c2.getValue().getSqlSegment().contains("capability ="), "未知能力仍应精确匹配");
    }

    @Test
    void pageByChannel_shouldClampSizeTo200() {
        when(mapper.selectPage(any(), any())).thenReturn(new Page<>());
        repo.pageByChannel(new ModelRepository.ModelPageQuery(5L, 3, 9999, null, null));
        org.mockito.ArgumentCaptor<IPage<GwModelDO>> pageCaptor =
                org.mockito.ArgumentCaptor.forClass(IPage.class);
        verify(mapper).selectPage(pageCaptor.capture(), any());
        assertEquals(200, pageCaptor.getValue().getSize(), "size 应钳制 200");
        assertEquals(3, pageCaptor.getValue().getCurrent(), "页码应透传");
    }

    @Test
    void countByChannel_shouldGroupAndMapToLong() {
        Map<String, Object> row = new HashMap<>();
        row.put("channel_id", 5L);
        row.put("cnt", 3L);
        when(mapper.selectMaps(any())).thenReturn(List.of(row));
        Map<Long, Long> out = repo.countByChannel();
        assertEquals(3L, out.get(5L));
    }

    @Test
    void countByChannelId_shouldFilterByChannel() {
        when(mapper.selectCount(any())).thenReturn(3L);
        long out = repo.countByChannelId(5L);
        assertEquals(3L, out);
        org.mockito.ArgumentCaptor<Wrapper<GwModelDO>> captor =
                org.mockito.ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper).selectCount(captor.capture());
        assertTrue(captor.getValue().getSqlSegment().contains("channel_id ="), "单渠道条件缺失");
    }
}
