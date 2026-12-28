package com.zone.llmgateway.web.audit;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.gateway.AuditSink;
import com.zone.llmgateway.domain.valueobject.ActorContext;
import com.zone.llmgateway.domain.valueobject.AuditEntry;
import com.zone.llmgateway.service.manager.ActorContextHolder;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.common.result.ZoneResult;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 批 4 T008：审计切面——成功/异常双录、异常不吞、actor 两态、resourceId 提取、掩码进 summary、
 * sink 故障不阻断业务。直调 around()（mock pjp）；织入路径由 boot 装配与 OperationAuditIT 覆盖。
 */
class AuditAspectTest {

    private final AuditSink sink = mock(AuditSink.class);
    private final GatewayProperties props = new GatewayProperties();
    private AuditAspect aspect;

    public record SampleData(Long id, String name) {
    }

    @BeforeEach
    void setUp() {
        aspect = new AuditAspect(sink, props);
    }

    @AfterEach
    void tearDown() {
        ActorContextHolder.clear();
    }

    private Audited audited(String action) {
        Audited a = mock(Audited.class);
        when(a.action()).thenReturn(action);
        when(a.resourceType()).thenReturn("app");
        when(a.resourceIdField()).thenReturn("id");
        return a;
    }

    @SuppressWarnings("unchecked")
    private AuditEntry lastEntry() {
        ArgumentCaptor<AuditEntry> cap = ArgumentCaptor.forClass(AuditEntry.class);
        verify(sink, times(1)).record(cap.capture());
        return cap.getValue();
    }

    @Test
    void success_recordsOk_withResourceId_andMaskedSummary() throws Throwable {
        ActorContextHolder.set(new ActorContext(1L, "admin", "PLATFORM_ADMIN", List.of()));
        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        when(pjp.getArgs()).thenReturn(new Object[]{"gated-key", 1});
        when(pjp.proceed()).thenReturn(ZoneResult.ok(new SampleData(9L, "gated-key")));

        Object out = aspect.around(pjp, audited("create_app"));

        assertTrue(out instanceof ZoneResult);
        AuditEntry e = lastEntry();
        assertEquals("OK", e.result());
        assertEquals("create_app", e.action());
        assertEquals("app", e.resourceType());
        assertEquals("9", e.resourceId());
        assertEquals(Long.valueOf(1L), e.actorMemberId());
        assertEquals("admin", e.actorName());
        assertEquals(AuditEntry.KIND_MEMBER, e.actorKind());
        assertTrue(e.summary().contains("gated-key"));
    }

    @Test
    void failure_recordsFailWithBizCode_andRethrows() throws Throwable {
        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        when(pjp.getArgs()).thenReturn(new Object[]{5L});
        ZoneBusinessException zbe = new ZoneBusinessException(BusinessError.DATA_CONFLICT, "存在引用");
        when(pjp.proceed()).thenThrow(zbe);

        ZoneBusinessException thrown = assertThrows(ZoneBusinessException.class,
                () -> aspect.around(pjp, audited("delete_app")));
        assertSame(zbe, thrown, "异常原样重抛不吞");
        AuditEntry e = lastEntry();
        assertEquals("FAIL", e.result());
        assertEquals("BIZ-4005", e.code(), "DATA_CONFLICT 错误码透传");
        assertEquals("delete_app", e.action());
        assertNull(e.resourceId());
    }

    @Test
    void noActor_meansSystem() throws Throwable {
        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        when(pjp.getArgs()).thenReturn(new Object[]{"x"});
        when(pjp.proceed()).thenReturn(ZoneResult.ok(new SampleData(3L, "x")));

        aspect.around(pjp, audited("create_app"));

        AuditEntry e = lastEntry();
        assertNull(e.actorMemberId());
        assertEquals("system", e.actorName());
        assertEquals(AuditEntry.KIND_SYSTEM, e.actorKind());
    }

    @Test
    void secretsInArgs_maskedInSummary() throws Throwable {
        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        when(pjp.getArgs()).thenReturn(new Object[]{"sk-llm-9f2c88b41a7e4d0cb6f1a9d3e5c70912"});
        when(pjp.proceed()).thenReturn(ZoneResult.ok(new SampleData(4L, "k")));

        aspect.around(pjp, audited("create_app"));

        AuditEntry e = lastEntry();
        assertFalse(e.summary().contains("9f2c88b41a7e4d0cb6f1a9d3e5c70912"));
        assertTrue(e.summary().contains("••••"));
    }

    @Test
    void overLongArgs_truncatedWithMark() throws Throwable {
        GatewayProperties small = new GatewayProperties();
        small.getAudit().setSummaryMaxChars(80);
        AuditAspect tight = new AuditAspect(sink, small);
        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        when(pjp.getArgs()).thenReturn(new Object[]{"描述内容很长的载荷".repeat(30)});
        when(pjp.proceed()).thenReturn(ZoneResult.ok(new SampleData(5L, "t")));

        tight.around(pjp, audited("create_app"));

        AuditEntry e = lastEntry();
        assertTrue(e.summary().length() <= 80, "截断上限 " + e.summary().length());
        assertTrue(e.summary().contains("\"_truncated\":true"), "超限须带截断标记");
    }

    @Test
    void concurrentCalls_actorAndTraceStayThreadLocal() throws Throwable {
        // 10 并发各绑不同操作者：切面 ThreadLocal 读取不得串号
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(10);
        List<java.util.concurrent.Callable<AuditEntry>> tasks = new java.util.ArrayList<>();
        org.mockito.ArgumentCaptor<AuditEntry> cap = org.mockito.ArgumentCaptor.forClass(AuditEntry.class);
        try {
            for (int i = 0; i < 10; i++) {
                final long memberId = 100 + i;
                final String name = "user-" + i;
                tasks.add(() -> {
                    ActorContextHolder.set(new ActorContext(memberId, name, "MEMBER", List.of()));
                    try {
                        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
                        when(pjp.getArgs()).thenReturn(new Object[]{"x"});
                        when(pjp.proceed()).thenReturn(ZoneResult.ok(new SampleData(1L, "x")));
                        aspect.around(pjp, audited("create_app"));
                    } catch (Throwable ex) {
                        throw new RuntimeException(ex);
                    } finally {
                        ActorContextHolder.clear();
                    }
                    return null;
                });
            }
            java.util.concurrent.Future<?> all = null;
            java.util.concurrent.CompletableFuture.allOf(
                    tasks.stream().map(t -> java.util.concurrent.CompletableFuture.runAsync(() -> {
                        try { t.call(); } catch (Exception e) { throw new RuntimeException(e); }
                    }, pool)).toArray(java.util.concurrent.CompletableFuture[]::new)).join();
            org.mockito.Mockito.verify(sink, org.mockito.Mockito.times(10)).record(cap.capture());
            for (int i = 0; i < 10; i++) {
                final String expect = "user-" + i;
                assertTrue(cap.getAllValues().stream().anyMatch(e -> expect.equals(e.actorName())),
                        "操作者 " + expect + " 应有条目（ThreadLocal 不串号）");
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void aspect_neverBlocksBusiness_onSinkError() throws Throwable {
        org.mockito.Mockito.doThrow(new RuntimeException("sink down"))
                .when(sink).record(org.mockito.ArgumentMatchers.any(AuditEntry.class));
        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        when(pjp.getArgs()).thenReturn(new Object[]{"y"});
        when(pjp.proceed()).thenReturn(ZoneResult.ok(new SampleData(9L, "y")));

        Object out = aspect.around(pjp, audited("create_app"));

        assertTrue(out instanceof ZoneResult);
        verify(sink, times(1)).record(org.mockito.ArgumentMatchers.any(AuditEntry.class));
    }
}
