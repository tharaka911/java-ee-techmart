package org.nawwa.techmart.messaging;

import jakarta.ejb.ActivationConfigProperty;
import jakarta.ejb.EJB;
import jakarta.ejb.MessageDriven;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.MessageListener;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.nawwa.techmart.model.OrderStatus;
import org.nawwa.techmart.model.PurchaseOrder;
import org.nawwa.techmart.service.OrderCompletionTimer;
import org.nawwa.techmart.service.SystemMetrics;

import java.util.logging.Level;
import java.util.logging.Logger;

/** Receives order IDs from JMS and processes them in the background. */
@MessageDriven(activationConfig = {
        @ActivationConfigProperty(
                propertyName = "destinationLookup",
                propertyValue = "java:global/jms/OrderQueue"),
        @ActivationConfigProperty(
                propertyName = "destinationType",
                propertyValue = "jakarta.jms.Queue")
})
public class OrderProcessorMDB implements MessageListener {
    private static final Logger LOGGER = Logger.getLogger(OrderProcessorMDB.class.getName());

    @PersistenceContext(unitName = "techmartPU")
    private EntityManager entityManager;

    @EJB
    private OrderCompletionTimer completionTimer;

    @EJB
    private SystemMetrics metrics;

    @Override
    public void onMessage(Message message) {
        try {
            long orderId = Long.parseLong(message.getBody(String.class));
            PurchaseOrder order = entityManager.find(PurchaseOrder.class, orderId);
            if (order == null) {
                throw new IllegalArgumentException("Order " + orderId + " does not exist");
            }

            order.setStatus(OrderStatus.PROCESSING);
            // A container timer simulates an external operation without sleeping
            // on and blocking this MDB worker thread.
            completionTimer.schedule(orderId);
            LOGGER.info(() -> "JMS started processing order " + orderId);
        } catch (JMSException | RuntimeException exception) {
            metrics.orderFailed();
            LOGGER.log(Level.SEVERE, "Could not process JMS order message", exception);
            // Re-throwing allows the JMS provider to apply its redelivery policy.
            throw new IllegalStateException(exception);
        }
    }
}
