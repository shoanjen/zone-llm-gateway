package com.zone.llmgateway.domain;

import com.zone.llmgateway.domain.event.UsageRecorded;
import com.zone.llmgateway.domain.valueobject.UpstreamAttempt;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 网关异常携带每跳尝试的契约：失败访问行据此记录容灾链路。
 */
class GatewayExceptionTest {

    @Test
    void newException_shouldHaveNoAttempts() {
        assertTrue(new GatewayException(GatewayErrorCode.INVALID_API_KEY, "x", "01T").getAttempts().isEmpty());
    }

    @Test
    void withAttempts_shouldCarryHopsInOrderAndReturnSameInstance() {
        GatewayException e = new GatewayException(GatewayErrorCode.ALL_CHANNELS_FAILED, "x");
        List<UpstreamAttempt> hops = List.of(
                new UpstreamAttempt(1L, "mock-a", "http_500", 3),
                new UpstreamAttempt(2L, "mock-b", "http_502", 4));
        assertSame(e, e.withAttempts(hops));
        assertEquals(hops, e.getAttempts());
    }

    @Test
    void withAttempts_null_shouldClear() {
        GatewayException e = new GatewayException(GatewayErrorCode.ALL_CHANNELS_FAILED, "x")
                .withAttempts(List.of(new UpstreamAttempt(1L, "mock-a", "http_500", 3)));
        e.withAttempts(null);
        assertTrue(e.getAttempts().isEmpty());
    }

    @Test
    void budgetExceeded_shouldCarryPermissionSemantics() {
        GatewayErrorCode c = GatewayErrorCode.BUDGET_EXCEEDED;
        assertEquals(403, c.httpStatus());
        assertEquals("budget_exceeded", c.code());
        assertEquals("permission_error", c.type());
    }

    @Test
    void usageRecorded_shouldCarryExplicitCallMode() {
        UsageRecorded ev = UsageRecorded.builder().traceId("01T").httpStatus(200)
                .callMode("stream").createdAt(LocalDateTime.now()).build();
        assertEquals("stream", ev.getCallMode());
    }
}
