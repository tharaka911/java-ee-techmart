package org.nawwa.techmart.service;

import jakarta.annotation.Resource;
import jakarta.ejb.EJB;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import jakarta.jms.JMSConnectionFactory;
import jakarta.jms.JMSContext;
import jakarta.jms.Queue;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import org.nawwa.techmart.model.OrderItem;
import org.nawwa.techmart.error.BusinessException;
import org.nawwa.techmart.error.BusinessException.ErrorType;
import org.nawwa.techmart.model.OrderStatus;
import org.nawwa.techmart.model.Product;
import org.nawwa.techmart.model.PurchaseOrder;

import java.util.List;
import java.util.Map;

@Stateless
public class OrderService implements OrderServiceLocal {
    @PersistenceContext(unitName = "techmartPU")
    private EntityManager entityManager;

    @Inject
    @JMSConnectionFactory("java:comp/DefaultJMSConnectionFactory")
    private JMSContext jmsContext;

    @Resource(lookup = "java:global/jms/OrderQueue")
    private Queue orderQueue;

    @EJB
    private SystemMetrics metrics;

    @Override
    public PurchaseOrder placeOrder(Map<Long, Integer> cart) {
        if (cart == null || cart.isEmpty()) {
            throw new BusinessException(ErrorType.VALIDATION, "The cart is empty");
        }

        PurchaseOrder order = new PurchaseOrder(OrderStatus.QUEUED);

        for (Map.Entry<Long, Integer> entry : cart.entrySet()) {
            int quantity = entry.getValue();
            if (quantity < 1) {
                throw new BusinessException(ErrorType.VALIDATION, "Invalid item quantity");
            }

            // A database write lock prevents two checkouts from overselling stock.
            Product product = entityManager.find(
                    Product.class, entry.getKey(), LockModeType.PESSIMISTIC_WRITE);

            if (product == null) {
                throw new BusinessException(
                        ErrorType.NOT_FOUND, "Product " + entry.getKey() + " does not exist");
            }
            if (product.getStockQuantity() < quantity) {
                throw new BusinessException(
                        ErrorType.CONFLICT, "Not enough stock for " + product.getName());
            }

            product.setStockQuantity(product.getStockQuantity() - quantity);
            order.addItem(new OrderItem(product, quantity));
        }

        entityManager.persist(order);
        entityManager.flush(); // Ensures the generated order ID is available.

        // The checkout returns quickly; the MDB receives this message later.
        jmsContext.createProducer().send(orderQueue, order.getId().toString());
        metrics.orderQueued();
        return order;
    }

    @Override
    public List<PurchaseOrder> findAll() {
        return entityManager.createQuery(
                        "SELECT DISTINCT o FROM PurchaseOrder o LEFT JOIN FETCH o.items ORDER BY o.id DESC",
                        PurchaseOrder.class)
                .getResultList();
    }
}
