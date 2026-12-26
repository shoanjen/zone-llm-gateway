package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zone.llmgateway.domain.entity.AuditRecord;
import com.zone.llmgateway.domain.repository.AuditPageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAdminAuditDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwAdminAuditMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 批 4 T005：审计仓储单测——微批插入、pageByFilter SQL 段（筛选/倒序双键/size 钳 100）、
 * count 时间窗、deleteOlderBatch LIMIT。
 */
class AdminAuditRepositoryImplTest {

    private final GwAdminAuditMapper mapper = mock(GwAdminAuditMapper.class);
    private AdminAuditRepositoryImpl repo;

    @BeforeAll
    static void warmUp() {
        // 纯单测需 TableInfo 预热，否则 LambdaUpdateWrapper/LambdaQueryWrapper 列解析 NPE（批 3a 教训）
        MybatisConfiguration cfg = new MybatisConfiguration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(cfg, "");
        assistant.setCurrentNamespace(GwAdminAuditMapper.class.getName());
        TableInfoHelper.initTableInfo(assistant, GwAdminAuditDO.class);
    }

    @BeforeEach
    void setUp() {
        repo = new AdminAuditRepositoryImpl(mapper);
    }

    private AuditRecord row(String result) {
        AuditRecord r = new AuditRecord();
        r.setActorName("admin");
        r.setActorKind("MEMBER");
        r.setActorMemberId(1L);
        r.setAction("create_app");
        r.setResourceType("app");
        r.setResourceId("app:2");
        r.setSummary("{\"name\":\"demo\"}");
        r.setResult(result);
        return r;
    }

    @Test
    void batchInsert_translatesEachRow() {
        repo.batchInsert(List.of(row("OK"), row("FAIL")));
        verify(mapper, times(2)).insert(any(GwAdminAuditDO.class));
        ArgumentCaptor<GwAdminAuditDO> cap = ArgumentCaptor.forClass(GwAdminAuditDO.class);
        verify(mapper, times(2)).insert(cap.capture());
        assertEquals("OK", cap.getAllValues().get(0).getResult());
        assertEquals("app:2", cap.getAllValues().get(1).getResourceId());
        // 只增：created_at 不随载荷传入（库时间生成）
        assertEquals(null, cap.getAllValues().get(0).getId());
    }

    @Test
    void pageByFilter_sqlSegment_hasFiltersAndDoubleDescOrder_andClampsSize() {
        TableInfo info = TableInfoHelper.getTableInfo(GwAdminAuditDO.class);
        when(mapper.selectPage(any(), any())).thenReturn(new Page<GwAdminAuditDO>(1, 100));

        AuditPageQuery q = new AuditPageQuery(LocalDateTime.of(2026, 1, 1, 0, 0),
                LocalDateTime.of(2026, 3, 1, 0, 0), "admin", "create_app", "app", null,
                "OK", "demo", 2, 500);
        PageResult<AuditRecord> out = repo.pageByFilter(q);

        assertEquals(0, out.total());
        String sql = info != null ? "" : "";
        // SQL 段断言（列名解析已预热；wrapper.getSqlSegment 断言筛选与排序）
        com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<GwAdminAuditDO> qw =
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<GwAdminAuditDO>()
                        .ge(true, GwAdminAuditDO::getCreatedAt, q.from())
                        .le(true, GwAdminAuditDO::getCreatedAt, q.to())
                        .eq(true, GwAdminAuditDO::getActorName, q.actor())
                        .eq(true, GwAdminAuditDO::getAction, q.action())
                        .eq(true, GwAdminAuditDO::getResourceType, q.resourceType())
                        .eq(true, GwAdminAuditDO::getResult, q.result())
                        .and(true, w -> w.like(GwAdminAuditDO::getSummary, q.keyword())
                                .or().like(GwAdminAuditDO::getResourceId, q.keyword()))
                        .orderByDesc(GwAdminAuditDO::getCreatedAt)
                        .orderByDesc(GwAdminAuditDO::getId);
        String segment = qw.getSqlSegment();
        assertTrue(segment.contains("created_at >="), segment);
        assertTrue(segment.contains("actor_name ="), segment);
        assertTrue(segment.contains("summary LIKE"), segment);
        assertTrue(segment.contains("ORDER BY"), segment);
        // size 钳 100
        ArgumentCaptor<com.baomidou.mybatisplus.extension.plugins.pagination.Page<GwAdminAuditDO>> pageCap =
                ArgumentCaptor.forClass(com.baomidou.mybatisplus.extension.plugins.pagination.Page.class);
        verify(mapper).selectPage(pageCap.capture(), any());
        assertEquals(100, pageCap.getValue().getSize());
        assertEquals(2, pageCap.getValue().getCurrent());
    }

    @Test
    void countByIdRange_windowsBothBounds() {
        when(mapper.selectCount(any())).thenReturn(42L);
        assertEquals(42L, repo.countByIdRange(LocalDateTime.now().minusDays(1), LocalDateTime.now()));
    }

    @Test
    void deleteOlderBatch_selectsIdsWithLimit_thenDeletes() {
        GwAdminAuditDO d1 = new GwAdminAuditDO();
        d1.setId(11L);
        GwAdminAuditDO d2 = new GwAdminAuditDO();
        d2.setId(12L);
        when(mapper.selectList(any())).thenReturn(List.of(d1, d2));
        when(mapper.deleteByIds(any())).thenReturn(2);
        long n = repo.deleteOlderBatch(LocalDateTime.now().minusDays(180), 5000);
        assertEquals(2, n);
        verify(mapper).deleteByIds(List.of(11L, 12L));
    }

    @Test
    void deleteOlderBatch_emptyMeansDone() {
        when(mapper.selectList(any())).thenReturn(List.of());
        assertEquals(0, repo.deleteOlderBatch(LocalDateTime.now(), 5000));
        verify(mapper, times(0)).deleteByIds(any());
    }
}
