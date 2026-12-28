package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.response.AuditDetailRes;
import com.zone.llmgateway.service.response.AuditRowRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.service.AuditQueryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 批 4 T015 装配：/audit/page|detail|export.csv 路由与信封；GET 导出 POJO 绑定；
 * @RequireRole{PA,RO} 由 RoleCheckInterceptor 运行时裁决（standalone 不织入，注解矩阵由 T019 对账测试守护）。
 */
class AuditControllerRouteTest {

    private final AuditQueryService service = mock(AuditQueryService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new AuditController(service)).build();
    }

    private AuditRowRes row() {
        return new AuditRowRes(11L, LocalDateTime.of(2026, 12, 26, 9, 41), "admin", "MEMBER", 1L,
                "create_app", "app", "app:2", "{\"name\":\"demo\"}", "OK", null, "t-1");
    }

    @Test
    void page_returnsEnvelope_andPassesFilters() throws Exception {
        when(service.page(any())).thenReturn(new PageRes<>(List.of(row()), 1));
        mvc.perform(post("/api/admin/v1/audit/page").contentType("application/json")
                        .content("{\"page\":1,\"size\":20,\"actor\":\"admin\",\"result\":\"OK\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].id").value(11))
                .andExpect(jsonPath("$.data.records[0].summaryBrief").value("{\"name\":\"demo\"}"))
                .andExpect(jsonPath("$.data.total").value(1));
        ArgumentCaptor<com.zone.llmgateway.service.request.AuditPageReq> cap =
                ArgumentCaptor.forClass(com.zone.llmgateway.service.request.AuditPageReq.class);
        verify(service).page(cap.capture());
        assertEquals("admin", cap.getValue().getActor());
        assertEquals("OK", cap.getValue().getResult());
    }

    @Test
    void detail_returnsFullSummary() throws Exception {
        when(service.detail(11L)).thenReturn(new AuditDetailRes(11L, LocalDateTime.of(2026, 12, 26, 9, 41),
                1L, "admin", "MEMBER", "create_app", "app", "app:2", "{\"full\":true}", "OK",
                null, "1.2.3.4", "t-1", "r-1"));
        mvc.perform(post("/api/admin/v1/audit/detail").contentType("application/json").content("{\"id\":11}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary").value("{\"full\":true}"))
                .andExpect(jsonPath("$.data.clientIp").value("1.2.3.4"));
    }

    @Test
    void exportCsv_streamsAttachment_withBomAndHeader() throws Exception {
        when(service.exportCsv(any())).thenReturn(
                "\ufeff时间,动作\n2026-12-26,create_app\n".getBytes(StandardCharsets.UTF_8));
        byte[] out = mvc.perform(get("/api/admin/v1/audit/export.csv?page=1&size=100&result=OK"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.matchesRegex(
                                "attachment; filename=operation-audit-\\d{14}\\.csv")))
                .andReturn().getResponse().getContentAsByteArray();
        String text = new String(out, StandardCharsets.UTF_8);
        assertTrue(text.startsWith("\ufeff时间"), "BOM 头");
        assertTrue(text.contains("create_app"));
    }
}
