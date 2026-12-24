package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.RouteRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.domain.gateway.CredentialGateway;
import com.zone.llmgateway.service.manager.ActorContextHolder;
import com.zone.llmgateway.service.request.AppApprovalPolicyReq;
import com.zone.llmgateway.service.response.AppApprovalPolicyRes;
import com.zone.llmgateway.service.service.impl.AppAdminServiceImpl;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 批 3b US3（T020）：审批门槛配置——两列覆盖 / null 保持现值 / 只动门槛不碰在途单 / 越权拒绝。
 */
class AppApprovalPolicyTest {

    private final AppRepository appRepository = mock(AppRepository.class);
    private final ApprovalService approvalService = mock(ApprovalService.class);
    private final AppAdminService svc = new AppAdminServiceImpl(appRepository,
            mock(ApiKeyRepository.class), mock(RouteRepository.class), mock(TeamRepository.class),
            mock(MemberRepository.class), mock(CredentialGateway.class),
            mock(org.springframework.context.ApplicationEventPublisher.class),
            TxTestSupport.passthrough(), new com.zone.llmgateway.service.converter.AppConverter(),
            new com.zone.llmgateway.service.converter.ApiKeyConverter(),
            mock(com.zone.llmgateway.service.manager.KeyIssuer.class), approvalService);

    private App app;

    @BeforeEach
    void setUp() {
        app = new App();
        app.setId(1L);
        app.setAppCode("demo");
        app.setName("演示应用");
        app.setTeamId(9L);
        app.setStatus(1);
        app.setApprovalKeyIssue(0);
        app.setApprovalQuotaIncrease(0);
        when(appRepository.requireById(1L)).thenReturn(app);
    }

    private AppApprovalPolicyReq req(Boolean keyIssue, Boolean quota) {
        AppApprovalPolicyReq r = new AppApprovalPolicyReq();
        r.setAppId(1L);
        r.setKeyIssue(keyIssue);
        r.setQuotaIncrease(quota);
        return r;
    }

    @Test
    void setPolicy_overridesBothColumns() {
        AppApprovalPolicyRes res = svc.setApprovalPolicy(req(true, true));
        verify(appRepository).setApprovalPolicy(1L, 1, 1);
        assertEquals(1L, res.appId());
        assertTrue(res.keyIssue());
        assertTrue(res.quotaIncrease());
    }

    @Test
    void setPolicy_nullKeepsCurrentValue() {
        app.setApprovalKeyIssue(1);
        app.setApprovalQuotaIncrease(0);
        svc.setApprovalPolicy(req(null, null));
        verify(appRepository).setApprovalPolicy(1L, 1, 0);
    }

    @Test
    void setPolicy_doesNotTouchInFlightRequests() {
        svc.setApprovalPolicy(req(false, false));
        verify(appRepository).setApprovalPolicy(1L, 0, 0);
        verifyNoInteractions(approvalService);
    }

    @Test
    void setPolicy_outOfTeamScope_rejected() {
        ActorContextHolder.set(new com.zone.llmgateway.domain.valueobject.ActorContext(
                9L, "ta", "MEMBER", java.util.List.of(2L)));
        try {
            ZoneBusinessException e = assertThrows(ZoneBusinessException.class,
                    () -> svc.setApprovalPolicy(req(true, null)));
            assertEquals("BIZ-4003", e.getError().getCode());
            assertFalse(e.getMessage().isEmpty());
        } finally {
            ActorContextHolder.clear();
        }
    }
}
