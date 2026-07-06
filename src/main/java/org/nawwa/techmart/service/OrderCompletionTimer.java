package org.nawwa.techmart.service;

import jakarta.annotation.Resource;
import jakarta.ejb.EJB;
import jakarta.ejb.Stateless;
import jakarta.ejb.Timeout;
import jakarta.ejb.Timer;
import jakarta.ejb.TimerConfig;
import jakarta.ejb.TimerService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.nawwa.techmart.model.OrderStatus;
import org.nawwa.techmart.model.PurchaseOrder;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Simulates a slow external payment/shipping operation without blocking the MDB.
 *
 * The non-persistent timer is only for demonstrating visible asynchronous state
 * changes. A production application would complete the order from real external
 * service responses rather than using a fixed delay.
 */
@Stateless
public class OrderCompletionTimer {
    private static final Logger LOGGER = Logger.getLogger(OrderCompletionTimer.class.getName());
    private static final long DEMO_PROCESSING_DELAY_MILLISECONDS = 3_000;

    @Resource
    private TimerService timerService;

    @PersistenceContext(unitName = "techmartPU")
    private EntityManager entityManager;

    @EJB
    private NotificationService notificationService;

    @EJB
    private SystemMetrics metrics;

    /** Schedules completion and immediately gives the MDB thread back to GlassFish. */
    public void schedule(long orderId) {
        TimerConfig config = new TimerConfig(orderId, false);
        timerService.createSingleActionTimer(DEMO_PROCESSING_DELAY_MILLISECONDS, config);
    }

    /** GlassFish invokes this callback approximately three seconds later. */
    @Timeout
    public void complete(Timer timer) {
        long orderId = (Long) timer.getInfo();

        try {
            PurchaseOrder order = entityManager.find(PurchaseOrder.class, orderId);
            if (order == null) {
                throw new IllegalStateException("Order " + orderId + " does not exist");
            }

            // Ignore a duplicate callback if this order has already finished.
            if (order.getStatus() != OrderStatus.PROCESSING) {
                return;
            }

            order.setStatus(OrderStatus.COMPLETED);
            metrics.orderCompleted();
            notificationService.sendOrderConfirmation(orderId);
            LOGGER.info(() -> "Timer completed order " + orderId);
        } catch (RuntimeException exception) {
            metrics.orderFailed();
            LOGGER.log(Level.SEVERE, "Could not complete timed order " + orderId, exception);
            throw exception;
        }
    }
}
