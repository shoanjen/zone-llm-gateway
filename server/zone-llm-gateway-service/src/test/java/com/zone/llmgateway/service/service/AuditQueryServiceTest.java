package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.entity.AuditRecord;
import com.zone.llmgateway.domain.repository.AdminAuditRepository;
import com.zone.llmgateway.domain.repository.AuditPageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.service.request.AuditPageReq;
import com.zone.llmgateway.service.response.AuditDetailRes;
import com.zone.llmgateway.service.response.PageRes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 批 4 US2（T013）：审计查询服务——时间缺省近 7 天、跨度 ≤92 天 BIZ-4001、size 钳 100、
 * 筛选矩阵透传、detail 全量与不存在 BIZ-4004、导出 5 万护栏（quickstart §3）。
 */
class AuditQueryServiceTest {

    private final AdminAuditRepository repository = mock(AdminAuditRepository.class);
    private AuditQueryService svc;

    @BeforeEach
    void setUp() {
        com.zone.llmgateway.common.config.GatewayProperties props = new com.zone.llmgateway.common.config.GatewayProperties();
        svc = new com.zone.llmgateway.service.service.impl.AuditQueryServiceImpl(repository, props);
        when(repository.pageByFilter(any())).thenReturn(new PageResult<>(List.of(), 0));
    }

    private AuditRecord row(long id) {
        AuditRecord r = new AuditRecord();
        r.setId(id);
        r.setActorName("admin");
        r.setActorKind("MEMBER");
        r.setActorMemberId(1L);
        r.setAction("create_app");
        r.setResourceType("app");
        r.setResourceId("app:" + id);
        r.setSummary("{\"name\":\"demo\"}");
        r.setResult("OK");
        r.setTraceId("t-1");
        return r;
    }

    @Test
    void page_defaultsToLastSevenDays_whenFromToBlank() {
        svc.page(new AuditPageReq());
        ArgumentCaptor<AuditPageQuery> cap = ArgumentCaptor.forClass(AuditPageQuery.class);
        verify(repository).pageByFilter(cap.capture());
        LocalDateTime from = cap.getValue().from();
        LocalDateTime to = cap.getValue().to();
        assertNotNull(from);
        assertNotNull(to);
        assertTrue(java.time.Duration.between(from, to).toDays() >= 6
                && java.time.Duration.between(from, to).toDays() <= 8, "缺省窗口=近 7 天");
    }

    @Test
    void page_spanOver92Days_rejected() {
        AuditPageReq req = new AuditPageReq();
        req.setFrom(LocalDateTime.of(2026, 1, 1, 0, 0));
        req.setTo(LocalDateTime.of(2026, 6, 30, 0, 0));
        var e = assertThrows(com.zone.middleware.common.exception.ZoneBusinessException.class, () -> svc.page(req));
        assertEquals("BIZ-4001", e.getError().getCode());
    }

    @Test
    void page_spanAt92Days_accepted() {
        AuditPageReq req = new AuditPageReq();
        req.setFrom(LocalDateTime.of(2026, 1, 1, 0, 0));
        req.setTo(LocalDateTime.of(2026, 4, 3, 0, 0));   // 92 天
        svc.page(req);
    }

    @Test
    void page_sizeClampedTo100() {
        AuditPageReq req = new AuditPageReq();
        req.setSize(1000);
        svc.page(req);
        ArgumentCaptor<AuditPageQuery> cap = ArgumentCaptor.forClass(AuditPageQuery.class);
        verify(repository).pageByFilter(cap.capture());
        assertEquals(100, cap.getValue().size());
    }

    @Test
    void page_passesFilterMatrix() {
        AuditPageReq req = new AuditPageReq();
        req.setFrom(LocalDateTime.of(2026, 2, 1, 0, 0));
        req.setTo(LocalDateTime.of(2026, 2, 20, 0, 0));
        req.setActor("admin");
        req.setAction("issue_key");
        req.setResourceType("api_key");
        req.setResourceId("api_key:5");
        req.setResult("FAIL");
        req.setKeyword("gated");
        svc.page(req);
        ArgumentCaptor<AuditPageQuery> cap = ArgumentCaptor.forClass(AuditPageQuery.class);
        verify(repository).pageByFilter(cap.capture());
        AuditPageQuery q = cap.getValue();
        assertEquals("admin", q.actor());
        assertEquals("issue_key", q.action());
        assertEquals("api_key", q.resourceType());
        assertEquals("api_key:5", q.resourceId());
        assertEquals("FAIL", q.result());
        assertEquals("gated", q.keyword());
    }

    @Test
    void page_mapsRows_withBriefSummary() {
        AuditRecord r = row(11L);
        r.setSummary("{\"name\":\"demo\",\"payload\":\"很长的全文...\"}");
        when(repository.pageByFilter(any())).thenReturn(new PageResult<>(List.of(r), 1));
        PageRes<com.zone.llmgateway.service.response.AuditRowRes> out = svc.page(new AuditPageReq());
        assertEquals(1, out.total());
        assertEquals(11L, out.records().get(0).id());
        assertEquals("create_app", out.records().get(0).action());
        assertTrue(out.records().get(0).summaryBrief().length() <= 120, "列表只带摘要");
    }

    @Test
    void detail_returnsFullSummary_unknownRejected() {
        AuditRecord r = row(11L);
        r.setClientIp("1.2.3.4");
        r.setCode(null);
        r.setSummary("{\"full\":true}");
        when(repository.findById(11L)).thenReturn(r);
        when(repository.findById(99L)).thenReturn(null);
        AuditDetailRes d = svc.detail(11L);
        assertEquals("{\"full\":true}", d.summary(), "明细=全文");
        assertEquals("1.2.3.4", d.clientIp());
        var e = assertThrows(com.zone.middleware.common.exception.ZoneBusinessException.class, () -> svc.detail(99L));
        assertEquals("BIZ-4004", e.getError().getCode());
    }

    @Test
    void exportCsv_guardAt50k() {
        when(repository.countByIdRange(any(), any())).thenReturn(50_001L);
        var e = assertThrows(com.zone.middleware.common.exception.ZoneBusinessException.class,
                () -> svc.exportRows(new AuditPageReq()));
        assertEquals("BIZ-4001", e.getError().getCode());
        Mockito.verify(repository, Mockito.never()).pageByFilter(any());
    }

    @Test
    void exportCsv_underGuard_returnsRows() {
        when(repository.countByIdRange(any(), any())).thenReturn(3L);
        when(repository.pageByFilter(any())).thenReturn(new PageResult<>(List.of(row(1L), row(2L), row(3L)), 3));
        List<com.zone.llmgateway.service.response.AuditRowRes> rows = svc.exportRows(new AuditPageReq());
        assertEquals(3, rows.size());
    }

    @Test
    void purge_loopsBatchesUntilZero() {
        com.zone.llmgateway.common.config.GatewayProperties props2 = new com.zone.llmgateway.common.config.GatewayProperties();
        var svc2 = new com.zone.llmgateway.service.service.impl.AuditQueryServiceImpl(repository, props2);
        when(repository.deleteOlderBatch(any(), org.mockito.ArgumentMatchers.eq(5000)))
                .thenReturn(5000L, 5000L, 0L);
        long n = svc2.purgeExpired();
        assertEquals(10_000L, n);
        verify(repository, org.mockito.Mockito.times(3)).deleteOlderBatch(any(), org.mockito.ArgumentMatchers.eq(5000));
    }

    @Test
    void purge_retentionFloorPreventsZeroWipe() {
        com.zone.llmgateway.common.config.GatewayProperties props2 = new com.zone.llmgateway.common.config.GatewayProperties();
        props2.getAudit().setRetentionDays(0);   // 误设 0 → 护栏按 7 天
        var svc2 = new com.zone.llmgateway.service.service.impl.AuditQueryServiceImpl(repository, props2);
        when(repository.deleteOlderBatch(any(), org.mockito.ArgumentMatchers.eq(5000))).thenReturn(0L);
        svc2.purgeExpired();
        ArgumentCaptor<LocalDateTime> cap = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(repository).deleteOlderBatch(cap.capture(), org.mockito.ArgumentMatchers.eq(5000));
        long days = java.time.Duration.between(cap.getValue(), LocalDateTime.now()).toHours() / 24;
        assertTrue(days >= 6 && days <= 8, "cutoff 应为 now-7 天（护栏生效），实际 " + days);
    }

    @Test
    void purge_freshRowsWithinRetention_untouchedByCutoff() {
        com.zone.llmgateway.common.config.GatewayProperties props2 = new com.zone.llmgateway.common.config.GatewayProperties();
        props2.getAudit().setRetentionDays(180);
        var svc2 = new com.zone.llmgateway.service.service.impl.AuditQueryServiceImpl(repository, props2);
        when(repository.deleteOlderBatch(any(), org.mockito.ArgumentMatchers.eq(5000))).thenReturn(0L);
        svc2.purgeExpired();
        ArgumentCaptor<LocalDateTime> cap = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(repository).deleteOlderBatch(cap.capture(), org.mockito.ArgumentMatchers.eq(5000));
        assertTrue(java.time.Duration.between(cap.getValue(), LocalDateTime.now()).toDays() >= 179,
                "180 天保留 → cutoff≈now-180d（窗口内的行不被触碰）");
    }

    @Test
    void resultFilter_normalizesBlankToNull() {
        AuditPageReq req = new AuditPageReq();
        req.setResult("   ");
        svc.page(req);
        ArgumentCaptor<AuditPageQuery> cap = ArgumentCaptor.forClass(AuditPageQuery.class);
        verify(repository).pageByFilter(cap.capture());
        assertNull(cap.getValue().result());
    }
}
