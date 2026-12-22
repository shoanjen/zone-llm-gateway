package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.response.BudgetRowRes;
import com.zone.llmgateway.service.response.BudgetStatusSummaryRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.service.BudgetAdminService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 批 3a US3 装配：/budgets/page|save|status 路由与信封；@Valid 字段级 BIZ-4001。
 */
class BudgetControllerRouteTest {

    private final BudgetAdminService service = mock(BudgetAdminService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new BudgetController(service)).build();
    }

    @Test
    void page_returnsEnvelope() throws Exception {
        when(service.page(any())).thenReturn(new PageRes<>(List.of(
                new BudgetRowRes("APP", 5L, "demo", new BigDecimal("100.00"), 80, false,
                        new BigDecimal("85"), new BigDecimal("0.85"), "WATCH", "2026-12")), 1));
        mvc.perform(post("/api/admin/v1/budgets/page").contentType("application/json").content("{\"page\":1,\"size\":20}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].status").value("WATCH"));
    }

    @Test
    void save_bindsFields() throws Exception {
        when(service.save(any())).thenReturn(new BudgetRowRes("TEAM", 2L, "数据组",
                new BigDecimal("10.00"), 80, true, BigDecimal.ZERO, BigDecimal.ZERO, "NORMAL", "2026-12"));
        mvc.perform(post("/api/admin/v1/budgets/save").contentType("application/json")
                        .content("{\"targetType\":\"TEAM\",\"targetId\":2,\"budgetLimit\":10.00,\"hardStop\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hardStop").value(true));
        ArgumentCaptor<com.zone.llmgateway.service.request.BudgetSaveReq> cap =
                ArgumentCaptor.forClass(com.zone.llmgateway.service.request.BudgetSaveReq.class);
        verify(service).save(cap.capture());
        assertEquals(0, cap.getValue().getBudgetLimit().compareTo(new BigDecimal("10.00")));
        assertEquals(Boolean.TRUE, cap.getValue().getHardStop());
    }

    @Test
    void status_returnsSummary() throws Exception {
        when(service.status()).thenReturn(new BudgetStatusSummaryRes(1, 2, List.of()));
        mvc.perform(post("/api/admin/v1/budgets/status").contentType("application/json").content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overCount").value(2));
    }
}
