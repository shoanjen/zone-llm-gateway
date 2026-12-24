package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.valueobject.ActorContext;
import com.zone.llmgateway.service.manager.ActorContextHolder;
import com.zone.llmgateway.service.response.ApprovalRowRes;
import com.zone.llmgateway.service.response.PendingCountRes;
import com.zone.llmgateway.service.service.ApprovalService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 批 3b T013/T024 装配：/approvals/* 路由与信封；范围裁决（PA=null 全量、TA=管辖团队）；
 * approve/reject/quota-submit 以当前成员 id 归属。
 */
class ApprovalControllerRouteTest {

    private final ApprovalService service = mock(ApprovalService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new ApprovalController(service)).build();
    }

    @AfterEach
    void tearDown() {
        ActorContextHolder.clear();
    }

    private ApprovalRowRes row() {
        return new ApprovalRowRes(11L, "KEY_ISSUE", 2L, "demo", 1L, 7L, "爱丽丝",
                "PENDING", false, Map.of("name", "ci-bot"), null, null, null, null, null);
    }

    @Test
    void page_platformAdmin_scopeIsNull_andEnvelopeIsPageRes() throws Exception {
        ActorContextHolder.set(new ActorContext(1L, "admin", "PLATFORM_ADMIN", List.of()));
        when(service.page(any(), isNull())).thenReturn(new PageResult<>(List.of(row()), 1));
        mvc.perform(post("/api/admin/v1/approvals/page").contentType("application/json")
                        .content("{\"page\":1,\"size\":20}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].id").value(11))
                .andExpect(jsonPath("$.data.total").value(1));
        verify(service).page(any(), isNull());
    }

    @Test
    void page_teamAdmin_scopeIsManagedTeams() throws Exception {
        ActorContextHolder.set(new ActorContext(9L, "ta", "MEMBER", List.of(2L)));
        when(service.page(any(), eq(List.of(2L)))).thenReturn(new PageResult<>(List.of(), 0));
        mvc.perform(post("/api/admin/v1/approvals/page").contentType("application/json")
                        .content("{\"page\":1,\"size\":20,\"type\":\"QUOTA_INCREASE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        verify(service).page(any(), eq(List.of(2L)));
    }

    @Test
    void pendingCount_returnsCountEnvelope() throws Exception {
        ActorContextHolder.set(new ActorContext(1L, "admin", "PLATFORM_ADMIN", List.of()));
        when(service.pendingCount(isNull())).thenReturn(3L);
        mvc.perform(post("/api/admin/v1/approvals/pending-count").contentType("application/json").content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(3));
    }

    @Test
    void approve_usesCurrentMemberId() throws Exception {
        ActorContextHolder.set(new ActorContext(9L, "ta", "MEMBER", List.of(2L)));
        when(service.approve(any(), eq(9L))).thenReturn(row());
        mvc.perform(post("/api/admin/v1/approvals/approve").contentType("application/json").content("{\"id\":11}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"));
        verify(service).approve(any(), eq(9L));
    }

    @Test
    void quotaSubmit_bindsFields_andUsesCurrentMemberId() throws Exception {
        ActorContextHolder.set(new ActorContext(7L, "alice", "MEMBER", List.of(1L)));
        when(service.submitQuota(any(), eq(7L))).thenReturn(row());
        mvc.perform(post("/api/admin/v1/approvals/quota-submit").contentType("application/json")
                        .content("{\"appId\":2,\"field\":\"MONTHLY_QUOTA\",\"desiredValue\":3000000,\"reason\":\"扩容\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(11));
        verify(service).submitQuota(any(), eq(7L));
    }
}
