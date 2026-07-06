package org.nawwa.techmart.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SystemMetricsTest {
    @Test
    void recordsOrderCounters() {
        SystemMetrics metrics = new SystemMetrics();

        metrics.orderQueued();
        metrics.orderCompleted();

        assertEquals(1L, metrics.snapshot().get("ordersQueued"));
        assertEquals(1L, metrics.snapshot().get("ordersCompleted"));
        assertEquals(0L, metrics.snapshot().get("ordersFailed"));
    }
}
