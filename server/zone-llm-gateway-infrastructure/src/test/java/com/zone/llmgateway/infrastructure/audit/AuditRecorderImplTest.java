package com.zone.llmgateway.infrastructure.audit;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.entity.AuditRecord;
import com.zone.llmgateway.domain.gateway.AuditSink;
import com.zone.llmgateway.domain.repository.AdminAuditRepository;
import com.zone.llmgateway.domain.valueobject.AuditEntry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 批 4 T007：审计发射器——入队满丢弃计数、flushBatch 转换落库、enabled=false 仅计数、stop 排空。
 */
class AuditRecorderImplTest {

    private final AdminAuditRepository repository = mock(AdminAuditRepository.class);
    private GatewayProperties props;
    private AuditRecorderImpl recorder;

    @BeforeEach
    void setUp() {
        props = new GatewayProperties();
        props.getAudit().setQueueCapacity(2);
        props.getAudit().setBatchSize(10);
        recorder = new AuditRecorderImpl(repository, props);
    }

    private AuditEntry entry(String action) {
        return new AuditEntry(1L, "admin", AuditEntry.KIND_MEMBER, action,
                "app", "app:2", "{\"name\":\"x\"}", AuditEntry.RESULT_OK, null,
                "1.2.3.4", "t-1", "r-1");
    }

    @Test
    void record_thenFlush_persistsTranslatedRows() {
        recorder.record(entry("create_app"));
        recorder.record(entry("delete_app"));
        assertEquals(2, recorder.queued());
        recorder.flushBatch(new java.util.ArrayList<>(List.of(
                entry("create_app"), entry("delete_app"))));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<AuditRecord>> cap = ArgumentCaptor.forClass(List.class);
        verify(repository).batchInsert(cap.capture());
        List<AuditRecord> rows = cap.getValue();
        assertEquals(2, rows.size());
        assertEquals("MEMBER", rows.get(0).getActorKind());
        assertEquals("create_app", rows.get(0).getAction());
        assertEquals("t-1", rows.get(0).getTraceId());
    }

    @Test
    void queueFull_dropsAndCounts() {
        recorder.record(entry("a"));
        recorder.record(entry("b"));
        recorder.record(entry("c"));   // 队列容量 2 → 丢弃
        recorder.record(entry("d"));   // 再丢弃
        assertEquals(2, recorder.droppedCount());
        assertEquals(2, recorder.queued());
        verify(repository, never()).batchInsert(anyList());
    }

    @Test
    void disabled_onlyCounts_neverQueues() {
        props.getAudit().setEnabled(false);
        recorder.record(entry("a"));
        recorder.record(entry("b"));
        assertEquals(2, recorder.droppedCount());
        assertEquals(0, recorder.queued());
    }

    @Test
    void stop_drainsRemaining_synchronously() {
        recorder.record(entry("a"));
        recorder.record(entry("b"));
        recorder.stop();   // 排空：剩余条目同步落库
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<AuditRecord>> cap = ArgumentCaptor.forClass(List.class);
        verify(repository).batchInsert(cap.capture());
        assertEquals(2, cap.getValue().size());
        assertEquals(0, recorder.queued());
    }

    @Test
    void flushFailure_countsAsDropped_notThrown() {
        org.mockito.Mockito.doThrow(new RuntimeException("db down"))
                .when(repository).batchInsert(anyList());
        recorder.record(entry("a"));
        List<AuditEntry> batch = new java.util.ArrayList<>(List.of(entry("a")));
        recorder.flushBatch(batch);   // 不得抛出
        assertEquals(1, recorder.droppedCount());
        assertTrue(recorder.droppedCount() > 0);
    }
}
