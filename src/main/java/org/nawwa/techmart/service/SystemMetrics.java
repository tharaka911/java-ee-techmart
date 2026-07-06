package org.nawwa.techmart.service;

import jakarta.ejb.Lock;
import jakarta.ejb.LockType;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One shared singleton records simple application-level measurements.
 */
@Singleton(name = "SystemMetrics")
@Startup
public class SystemMetrics {
    private final LocalDateTime startedAt = LocalDateTime.now();
    private long ordersQueued;
    private long ordersCompleted;
    private long ordersFailed;

    @Lock(LockType.WRITE)
    public void orderQueued() { ordersQueued++; }

    @Lock(LockType.WRITE)
    public void orderCompleted() { ordersCompleted++; }

    @Lock(LockType.WRITE)
    public void orderFailed() { ordersFailed++; }

    @Lock(LockType.READ)
    public Map<String, Object> snapshot() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("startedAt", startedAt.toString());
        result.put("ordersQueued", ordersQueued);
        result.put("ordersCompleted", ordersCompleted);
        result.put("ordersFailed", ordersFailed);
        return result;
    }
}
