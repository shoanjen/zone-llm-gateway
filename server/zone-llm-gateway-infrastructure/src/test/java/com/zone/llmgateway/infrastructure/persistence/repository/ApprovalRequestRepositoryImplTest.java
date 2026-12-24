package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.zone.llmgateway.domain.entity.ApprovalRequest;
import com.zone.llmgateway.domain.repository.ApprovalQuery;
import com.zone.llmgateway.domain.valueobject.ApprovalStatus;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwApprovalRequestDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwApprovalRequestMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 批 3b：申请仓储 CAS 语义与范围筛选（mapper 桩）。
 */
class ApprovalRequestRepositoryImplTest {

    private final GwApprovalRequestMapper mapper = mock(GwApprovalRequestMapper.class);
    private final ApprovalRequestRepositoryImpl repo = new ApprovalRequestRepositoryImpl(mapper);

    @BeforeAll
    static void warm() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""),
                GwApprovalRequestDO.class);
    }

    @Test
    void casDecide_returnsAffectedRows_andRepoSurfacesBoolean() {
        when(mapper.casDecide(eq(9L), eq("APPROVED"), anyLong(), any(), any(), any())).thenReturn(1, 0);
        assertTrue(repo.decide(9L, ApprovalStatus.APPROVED, 1L, null, null));
        assertFalse(repo.decide(9L, ApprovalStatus.APPROVED, 1L, null, null), "并发第二人=0 行→false");
    }

    @Test
    void existsPending_shouldQueryCountWithPendingConstraint() {
        when(mapper.selectCount(any())).thenReturn(1L, 0L);
        assertTrue(repo.existsPending(2L, "KEY_ISSUE", 7L, null));
        assertFalse(repo.existsPending(2L, "KEY_ISSUE", 7L, null));
        ArgumentCaptor<Wrapper<GwApprovalRequestDO>> w = ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper, org.mockito.Mockito.times(2)).selectCount(w.capture());
        String sql = w.getAllValues().get(0).getSqlSegment();
        assertTrue(sql.contains("pending_flag =") || sql.contains("pending_flag IS NOT NULL") || sql.contains("status ="),
                "在途约束须进 SQL: " + sql);
    }

    @Test
    void pageByScope_shouldFilterTeamsStatusType_andPage() {
        when(mapper.selectPage(any(), any())).thenAnswer(inv -> {
            com.baomidou.mybatisplus.extension.plugins.pagination.Page<GwApprovalRequestDO> p = inv.getArgument(0);
            p.setRecords(List.of());
            p.setTotal(0);
            return p;
        });
        repo.pageByScope(new ApprovalQuery(List.of(1L, 2L), "KEY_ISSUE", ApprovalStatus.PENDING, 1, 10));
        ArgumentCaptor<Wrapper<GwApprovalRequestDO>> w = ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper).selectPage(any(), w.capture());
        String sql = w.getValue().getSqlSegment();
        assertTrue(sql.contains("team_id"), "团队范围过滤缺失: " + sql);
        assertTrue(sql.contains("status ="), "状态过滤缺失: " + sql);
        assertTrue(sql.contains("type ="), "类型过滤缺失: " + sql);
    }

    @Test
    void pageByScope_platformScopeNullTeams_shouldOmitTeamFilter() {
        when(mapper.selectPage(any(), any())).thenAnswer(inv -> {
            com.baomidou.mybatisplus.extension.plugins.pagination.Page<GwApprovalRequestDO> p = inv.getArgument(0);
            p.setRecords(List.of());
            p.setTotal(0);
            return p;
        });
        repo.pageByScope(new ApprovalQuery(null, null, null, 1, 20));
        ArgumentCaptor<Wrapper<GwApprovalRequestDO>> w = ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper).selectPage(any(), w.capture());
        assertFalse(w.getValue().getSqlSegment().contains("team_id"), "平台全量不应带团队约束: " + w.getValue().getSqlSegment());
    }

    @Test
    void save_shouldInsertWithPendingFlagAndReturnId() {
        ApprovalRequest e = new ApprovalRequest();
        e.setType(com.zone.llmgateway.domain.valueobject.ApprovalType.KEY_ISSUE);
        e.setStatus(ApprovalStatus.PENDING);
        e.setAppId(2L);
        e.setTeamId(1L);
        e.setApplicantMemberId(7L);
        e.setPayload(java.util.Map.of("name", "x"));
        when(mapper.insert(any(GwApprovalRequestDO.class))).thenAnswer(inv -> {
            ((GwApprovalRequestDO) inv.getArgument(0)).setId(42L);
            return 1;
        });
        ApprovalRequest saved = repo.save(e);
        assertEquals(42L, saved.getId());
        ArgumentCaptor<GwApprovalRequestDO> d = ArgumentCaptor.forClass(GwApprovalRequestDO.class);
        verify(mapper).insert(d.capture());
        assertEquals(1, d.getValue().getPendingFlag(), "在途必须 pending_flag=1");
    }
}
