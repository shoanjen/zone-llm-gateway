package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.service.StatsService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 批 3a US1 管理面装配：/stats/by-team|by-member|by-key 动作式 POST 路由与 ZoneResult 信封（code "200"）。
 */
class StatsControllerRouteTest {

    private final StatsService statsService = mock(StatsService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new StatsController(statsService)).build();
    }

    @Test
    void byTeam_shouldRouteAndReturnEnvelope() throws Exception {
        when(statsService.byTeam(any())).thenReturn(List.of(
                new com.zone.llmgateway.service.response.GroupRowRes("数据组", 5, 4, 60, 60, 120, new BigDecimal("1.00"), 100)));
        mvc.perform(post("/api/admin/v1/stats/by-team").contentType("application/json").content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("200"))
                .andExpect(jsonPath("$.data[0].key").value("数据组"));
    }

    @Test
    void allocation_postBindsGroupBy() throws Exception {
        when(statsService.allocation(any())).thenReturn(new com.zone.llmgateway.service.response.AllocationRes(
                List.of(), null,
                new com.zone.llmgateway.service.response.AllocationRowRes(null, "合计", null, 0, 0, 0, BigDecimal.ZERO, BigDecimal.ONE)));
        mvc.perform(post("/api/admin/v1/stats/allocation").contentType("application/json").content("{\"groupBy\":\"TEAM\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total.targetName").value("合计"));
        ArgumentCaptor<com.zone.llmgateway.service.request.AllocationReq> cap =
                ArgumentCaptor.forClass(com.zone.llmgateway.service.request.AllocationReq.class);
        verify(statsService).allocation(cap.capture());
        assertEquals("TEAM", cap.getValue().getGroupBy());
    }

    @Test
    void allocationCsv_getBindsQueryParams() throws Exception {
        when(statsService.exportAllocationCsv(any())).thenReturn("a,b\n");
        mvc.perform(get("/api/admin/v1/stats/allocation/export.csv")
                        .param("groupBy", "MEMBER").param("from", "2026-12-01").param("to", "2026-12-22"))
                .andExpect(status().isOk());
        ArgumentCaptor<com.zone.llmgateway.service.request.AllocationReq> cap =
                ArgumentCaptor.forClass(com.zone.llmgateway.service.request.AllocationReq.class);
        verify(statsService).exportAllocationCsv(cap.capture());
        assertEquals("MEMBER", cap.getValue().getGroupBy());
        assertEquals("2026-12-01", cap.getValue().getFrom());
    }

    @Test
    void byKey_shouldBindPageDefaults() throws Exception {
        when(statsService.byKey(any())).thenReturn(new PageRes<>(List.of(), 0));
        mvc.perform(post("/api/admin/v1/stats/by-key").contentType("application/json")
                        .content("{\"page\":1,\"size\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
        ArgumentCaptor<com.zone.llmgateway.service.request.KeyStatsPageReq> cap =
                ArgumentCaptor.forClass(com.zone.llmgateway.service.request.KeyStatsPageReq.class);
        verify(statsService).byKey(cap.capture());
        assertEquals(10, cap.getValue().getSize());
    }
}
