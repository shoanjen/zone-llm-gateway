package com.zone.llmgateway.service.service;

import com.zone.llmgateway.common.error.GatewayBizError;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.ApprovalRequest;
import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.ApprovalRequestRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.valueobject.ApprovalStatus;
import com.zone.llmgateway.domain.valueobject.ApprovalType;
import com.zone.llmgateway.service.manager.KeyIssuer;
import com.zone.llmgateway.service.request.ApprovalActReq;
import com.zone.llmgateway.service.request.ApprovalRejectReq;
import com.zone.llmgateway.service.request.KeyIssueReq;
import com.zone.llmgateway.service.request.QuotaSubmitReq;
import com.zone.llmgateway.service.response.KeyIssuedRes;
import com.zone.llmgateway.service.service.impl.ApprovalServiceImpl;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 批 3b US1/US2 服务状态机：提交/批准/驳回/撤回/领取 + CAS 幂等 + 门槛分流前置。
 */
class ApprovalServiceTest {

    private final ApprovalRequestRepository approvals = mock(ApprovalRequestRepository.class);
    private final AppRepository apps = mock(AppRepository.class);
    private final MemberRepository members = mock(MemberRepository.class);
    private final KeyIssuer keyIssuer = mock(KeyIssuer.class);
    private ApprovalServiceImpl svc;

    @BeforeEach
    void setUp() {
        svc = new ApprovalServiceImpl(approvals, apps, members, keyIssuer, TxTestSupport.passthrough());
        App app = new App();
        app.setId(2L);
        app.setTeamId(1L);
        app.setName("示例应用");
        app.setMonthlyTokenQuota(1_000_000L);
        when(apps.requireById(2L)).thenReturn(app);
        when(apps.findById(2L)).thenReturn(app);
        Member m = new Member();
        m.setId(7L);
        m.setName("爱丽丝");
        m.setStatus(1);
        when(members.findByIds(any())).thenReturn(List.of(m));
    }

    private ApprovalRequest pending(ApprovalType type) {
        ApprovalRequest r = new ApprovalRequest();
        r.setId(11L);
        r.setType(type);
        r.setAppId(2L);
        r.setTeamId(1L);
        r.setApplicantMemberId(7L);
        r.setStatus(ApprovalStatus.PENDING);
        r.setPendingFlag(1);
        r.setPayload(Map.of("name", "ci-bot"));
        return r;
    }

    @Test
    void submitKeyIssue_shouldCreatePendingRowWithPayloadSnapshot() {
        KeyIssueReq req = new KeyIssueReq();
        req.setAppId(2L);
        req.setName("ci-bot");
        req.setQpmLimit(10);
        when(approvals.existsPending(2L, "KEY_ISSUE", 7L, null)).thenReturn(false);
        when(approvals.save(any())).thenAnswer(i -> i.getArgument(0));
        var row = svc.submitKeyIssue(req, 7L);
        assertEquals("PENDING", row.status());
        assertEquals("ci-bot", row.payload().get("name"));
        verify(approvals).save(any());
    }

    @Test
    void submit_duplicateInFlight_rejected() {
        KeyIssueReq req = new KeyIssueReq();
        req.setAppId(2L);
        req.setName("ci-bot");
        when(approvals.existsPending(2L, "KEY_ISSUE", 7L, null)).thenReturn(true);
        assertThrows(ZoneBusinessException.class, () -> svc.submitKeyIssue(req, 7L));
        verify(approvals, never()).save(any());
    }

    @Test
    void approve_keyIssue_shouldNotIssueKey_andSetClaimWindow() {
        when(approvals.findById(11L)).thenReturn(pending(ApprovalType.KEY_ISSUE));
        when(approvals.decide(eq(11L), eq(ApprovalStatus.APPROVED), eq(1L), eq(null), any())).thenReturn(true);
        svc.approve(act(11L), 1L);
        verify(keyIssuer, never()).issue(anyLong(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
        verify(approvals).decide(eq(11L), eq(ApprovalStatus.APPROVED), eq(1L), eq(null), any());
    }

    @Test
    void approve_outOfScopeTeamAdmin_rejected() {
        when(approvals.findById(11L)).thenReturn(pending(ApprovalType.KEY_ISSUE));   // 单据 teamId=1
        com.zone.llmgateway.service.manager.ActorContextHolder.set(
                new com.zone.llmgateway.domain.valueobject.ActorContext(9L, "ta-other", "MEMBER", List.of(2L)));
        try {
            ZoneBusinessException e = assertThrows(ZoneBusinessException.class, () -> svc.approve(act(11L), 9L));
            assertEquals("BIZ-4003", e.getError().getCode(), "跨团队 TA 按 id 直批须拒");
            verify(approvals, never()).decide(anyLong(), any(), anyLong(), any(), any());
        } finally {
            com.zone.llmgateway.service.manager.ActorContextHolder.clear();
        }
    }

    @Test
    void reject_outOfScopeTeamAdmin_rejected() {
        when(approvals.findById(11L)).thenReturn(pending(ApprovalType.KEY_ISSUE));
        com.zone.llmgateway.service.manager.ActorContextHolder.set(
                new com.zone.llmgateway.domain.valueobject.ActorContext(9L, "ta-other", "MEMBER", List.of(2L)));
        try {
            ApprovalRejectReq rr = new ApprovalRejectReq();
            rr.setId(11L);
            rr.setReason("越权驳回");
            ZoneBusinessException e = assertThrows(ZoneBusinessException.class, () -> svc.reject(rr, 9L));
            assertEquals("BIZ-4003", e.getError().getCode());
            verify(approvals, never()).decide(anyLong(), any(), anyLong(), any(), any());
        } finally {
            com.zone.llmgateway.service.manager.ActorContextHolder.clear();
        }
    }

    @Test
    void approve_platformAdmin_anyTeam_allowed() {
        when(approvals.findById(11L)).thenReturn(pending(ApprovalType.KEY_ISSUE));
        when(approvals.decide(anyLong(), any(), anyLong(), any(), any())).thenReturn(true);
        com.zone.llmgateway.service.manager.ActorContextHolder.set(
                new com.zone.llmgateway.domain.valueobject.ActorContext(1L, "admin", "PLATFORM_ADMIN", List.of()));
        try {
            svc.approve(act(11L), 1L);
            verify(approvals).decide(eq(11L), eq(ApprovalStatus.APPROVED), eq(1L), eq(null), any());
        } finally {
            com.zone.llmgateway.service.manager.ActorContextHolder.clear();
        }
    }

    @Test
    void approve_secondActor_casLoserGetsTerminalEcho() {
        when(approvals.findById(11L)).thenReturn(pending(ApprovalType.KEY_ISSUE));
        when(approvals.decide(anyLong(), any(), anyLong(), any(), any())).thenReturn(false);
        ZoneBusinessException e = assertThrows(ZoneBusinessException.class, () -> svc.approve(act(11L), 2L));
        assertEquals("BIZ-7010", e.getError().getCode(), "并发落败者应得状态非法而非二次生效");
    }

    @Test
    void approve_quota_shouldApplyDesiredValue_onCasWin() {
        ApprovalRequest r = pending(ApprovalType.QUOTA_INCREASE);
        r.setField("MONTHLY_QUOTA");
        r.setPayload(Map.of("field", "MONTHLY_QUOTA", "currentValue", 1000000L, "desiredValue", 3000000L));
        when(approvals.findById(11L)).thenReturn(r);
        when(approvals.decide(anyLong(), any(), anyLong(), any(), any())).thenReturn(true);
        svc.approve(act(11L), 1L);
        verify(apps).setQuota(2L, "MONTHLY_QUOTA", java.math.BigDecimal.valueOf(3000000));
    }

    @Test
    void approve_quota_casLoser_mustNotTouchAppFields() {
        ApprovalRequest r = pending(ApprovalType.QUOTA_INCREASE);
        r.setField("BUDGET");
        r.setPayload(Map.of("field", "BUDGET", "desiredValue", 300L));
        when(approvals.findById(11L)).thenReturn(r);
        when(approvals.decide(anyLong(), any(), anyLong(), any(), any())).thenReturn(false);
        assertThrows(ZoneBusinessException.class, () -> svc.approve(act(11L), 1L));
        verify(apps, never()).setQuota(anyLong(), any(), any(java.math.BigDecimal.class));
    }

    @Test
    void reject_requiresReason_andMarks() {
        when(approvals.findById(11L)).thenReturn(pending(ApprovalType.KEY_ISSUE));
        when(approvals.decide(eq(11L), eq(ApprovalStatus.REJECTED), eq(1L), eq("暂缓"), eq(null))).thenReturn(true);
        ApprovalRejectReq rr = new ApprovalRejectReq();
        rr.setId(11L);
        rr.setReason("暂缓");
        svc.reject(rr, 1L);
        verify(approvals).decide(eq(11L), eq(ApprovalStatus.REJECTED), eq(1L), eq("暂缓"), eq(null));
    }

    @Test
    void cancel_onlyByApplicant() {
        when(approvals.findById(11L)).thenReturn(pending(ApprovalType.KEY_ISSUE));
        when(approvals.cancel(11L)).thenReturn(true);
        svc.cancel(act(11L), 7L);
        assertThrows(ZoneBusinessException.class, () -> svc.cancel(act(11L), 8L), "非申请人撤回拒绝");
    }

    @Test
    void claim_issuesOnce_forApplicant() {
        ApprovalRequest r = pending(ApprovalType.KEY_ISSUE);
        r.setStatus(ApprovalStatus.APPROVED);
        r.setPendingFlag(null);
        r.setClaimed(0);
        r.setClaimExpireAt(LocalDateTime.now().plusDays(6));
        r.setPayload(Map.of("name", "ci-bot", "qpmLimit", 10));
        when(approvals.findById(11L)).thenReturn(r);
        when(approvals.claim(11L)).thenReturn(true);
        when(keyIssuer.issue(eq(2L), eq("ci-bot"), any(), any(), any(), eq(10), any(), any(), eq(7L), eq(7L), eq("approval:11")))
                .thenReturn(new KeyIssuedRes(9L, "ci-bot", null, "sk-llm-x", "sk-llm-x…xxxx", null));
        KeyIssuedRes out = svc.claim(act(11L), 7L);
        assertNotNull(out.plaintext());
        verify(keyIssuer).issue(eq(2L), eq("ci-bot"), any(), any(), any(), eq(10), any(), any(), eq(7L), eq(7L), eq("approval:11"));
    }

    @Test
    void claim_expiredWindow_rejectedAndMarked() {
        ApprovalRequest r = pending(ApprovalType.KEY_ISSUE);
        r.setStatus(ApprovalStatus.APPROVED);
        r.setClaimed(0);
        r.setClaimExpireAt(LocalDateTime.now().minusHours(1));
        when(approvals.findById(11L)).thenReturn(r);
        ZoneBusinessException e = assertThrows(ZoneBusinessException.class, () -> svc.claim(act(11L), 7L));
        assertEquals("BIZ-7010", e.getError().getCode());
        verify(keyIssuer, never()).issue(anyLong(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void submitQuota_mustBeIncrease_overCurrent() {
        QuotaSubmitReq q = new QuotaSubmitReq();
        q.setAppId(2L);
        q.setField("MONTHLY_QUOTA");
        q.setDesiredValue(java.math.BigDecimal.valueOf(500_000));   // 现值 1,000,000 → 下调拒绝
        assertThrows(ZoneBusinessException.class, () -> svc.submitQuota(q, 7L));
        q.setDesiredValue(java.math.BigDecimal.valueOf(3_000_000));
        when(approvals.existsPending(anyLong(), any(), anyLong(), any())).thenReturn(false);
        when(approvals.save(any())).thenAnswer(i -> i.getArgument(0));
        var row = svc.submitQuota(q, 7L);
        assertEquals("PENDING", row.status());
        assertEquals(1000000L, ((Number) row.payload().get("currentValue")).longValue());
    }

    @Test
    void claim_issuanceFailure_propagatesBizCode_withinTx() {
        // 领取窗口内路由被停用等签发失败：BIZ 码原样传导（CAS+签发同事务，claimed 回滚不吞领取权）
        ApprovalRequest r = pending(ApprovalType.KEY_ISSUE);
        r.setStatus(ApprovalStatus.APPROVED);
        r.setPendingFlag(null);
        r.setClaimed(0);
        r.setClaimExpireAt(LocalDateTime.now().plusDays(1));
        when(approvals.findById(11L)).thenReturn(r);
        when(approvals.claim(11L)).thenReturn(true);
        when(keyIssuer.issue(anyLong(), any(), any(), any(), any(), any(), any(), any(), anyLong(), anyLong(), any()))
                .thenThrow(new ZoneBusinessException(
                        com.zone.llmgateway.common.error.GatewayBizError.ROUTE_NOT_FOUND, "route not found or disabled: 77"));
        ZoneBusinessException e = assertThrows(ZoneBusinessException.class, () -> svc.claim(act(11L), 7L));
        assertEquals("BIZ-7001", e.getError().getCode());
        verify(approvals).claim(11L);
    }

    @Test
    void submitQuota_currentUnlimited_rejected() {
        App unlim = new App();
        unlim.setId(3L);
        unlim.setTeamId(1L);
        unlim.setName("不限项目");
        unlim.setMonthlyTokenQuota(0L);   // 0=不限 → 「提额」语义不存在（申请正值实为加限）
        when(apps.requireById(3L)).thenReturn(unlim);
        QuotaSubmitReq q = new QuotaSubmitReq();
        q.setAppId(3L);
        q.setField("MONTHLY_QUOTA");
        q.setDesiredValue(java.math.BigDecimal.valueOf(5_000_000));
        ZoneBusinessException e = assertThrows(ZoneBusinessException.class, () -> svc.submitQuota(q, 7L));
        assertEquals("BIZ-4001", e.getError().getCode());
        // 预算未设同理：新设预算是加限不是提额，走管理员直接编辑
        q.setField("BUDGET");
        q.setDesiredValue(java.math.BigDecimal.valueOf(500));
        assertThrows(ZoneBusinessException.class, () -> svc.submitQuota(q, 7L));
    }

    private ApprovalActReq act(long id) {
        ApprovalActReq a = new ApprovalActReq();
        a.setId(id);
        return a;
    }
}
