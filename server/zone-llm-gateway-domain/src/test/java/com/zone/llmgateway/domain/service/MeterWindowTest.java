package com.zone.llmgateway.domain.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 实时监控窗口（spec admin-api R7 单元面）。
 */
class MeterWindowTest {

    @Test
    void window_shouldCountRequestsAndErrors() {
        MeterWindow w = new MeterWindow();
        w.recordRequest(true);
        w.recordRequest(true);
        w.recordRequest(false);
        assertEquals(3, w.requests5m());
        assertEquals(3, w.qpmRecent()); // 1min 窗口含当秒
        assertEquals(1.0 / 3, w.errorRate5m(), 1e-9);
    }

    @Test
    void window_streams_shouldIncDec() {
        MeterWindow w = new MeterWindow();
        w.streamOpened();
        w.streamOpened();
        assertEquals(2, w.activeStreams());
        w.streamClosed();
        assertEquals(1, w.activeStreams());
    }

    @Test
    void window_emptyErrorRate_shouldBeZero() {
        assertEquals(0, new MeterWindow().errorRate5m(), 1e-9);
        assertTrue(new MeterWindow().requests5m() == 0);
    }
}
