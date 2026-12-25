package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.ApprovalQuery;
import com.zone.llmgateway.domain.repository.ApprovalRequestRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.valueobject.ApprovalStatus;
import com.zone.llmgateway.service.manager.KeyIssuer;
import com.zone.llmgateway.service.request.ApprovalPageReq;
import com.zone.llmgateway.service.service.impl.ApprovalServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 批 3b US4（T023）：审批台范围装配——scopeTeamIds 原样透传（PA/RO=null 全量、TA=管辖团队）、
 * 类型/状态过滤入查询、缺省状态=PENDING、pendingCount 取库总数非页大小、pageMine 按申请人隔离。
 */
class ApprovalScopeTest {

    private final ApprovalRequestRepository approvals = mock(ApprovalRequestRepository.class);
    private final MemberRepository members = mock(MemberRepository.class);
    private ApprovalServiceImpl svc;

    @BeforeEach
    void setUp() {
        svc = new ApprovalServiceImpl(approvals, mock(AppRepository.class), members, mock(KeyIssuer.class),
                TxTestSupport.passthrough());
        when(approvals.pageByScope(any())).thenReturn(new PageResult<>(List.of(), 0));
        when(members.findByIds(any())).thenReturn(List.of());
    }

    @Test
    void page_passesScopeTypeAndStatus_toRepository() {
        ApprovalPageReq req = new ApprovalPageReq();
        req.setPage(2);
        req.setSize(20);
        req.setType("KEY_ISSUE");
        req.setStatus("APPROVED");
        svc.page(req, List.of(3L, 4L));
        ArgumentCaptor<ApprovalQuery> c = ArgumentCaptor.forClass(ApprovalQuery.class);
        verify(approvals).pageByScope(c.capture());
        ApprovalQuery q = c.getValue();
        assertEquals(List.of(3L, 4L), q.teamIds(), "TA 范围=管辖团队原样透传");
        assertEquals("KEY_ISSUE", q.type());
        assertEquals(ApprovalStatus.APPROVED, q.status());
        assertEquals(2, q.page());
        assertEquals(20, q.size());
    }

    @Test
    void page_platformAdminScope_nullMeansAll_defaultsPending() {
        ApprovalPageReq req = new ApprovalPageReq();
        svc.page(req, null);
        ArgumentCaptor<ApprovalQuery> c = ArgumentCaptor.forClass(ApprovalQuery.class);
        verify(approvals).pageByScope(c.capture());
        assertNull(c.getValue().teamIds(), "PA/RO=null → 不加团队过滤（全量）");
        assertNull(c.getValue().type());
        assertEquals(ApprovalStatus.PENDING, c.getValue().status(), "缺省 Tab=待批");
    }

    @Test
    void pendingCount_returnsRepositoryTotal_notPageSize() {
        when(approvals.pageByScope(any())).thenReturn(new PageResult<>(List.of(), 57));
        assertEquals(57, svc.pendingCount(List.of(3L)));
        ArgumentCaptor<ApprovalQuery> c = ArgumentCaptor.forClass(ApprovalQuery.class);
        verify(approvals).pageByScope(c.capture());
        assertEquals(ApprovalStatus.PENDING, c.getValue().status());
        assertEquals(1, c.getValue().page(), "只取 total，最小页探测");
        assertEquals(1, c.getValue().size());
    }

    @Test
    void pageMine_isolatedByApplicant() {
        when(approvals.pageByApplicant(7L, 1, 10)).thenReturn(new PageResult<>(List.of(), 0));
        svc.pageMine(7L, 1, 10);
        verify(approvals).pageByApplicant(7L, 1, 10);
    }
}
