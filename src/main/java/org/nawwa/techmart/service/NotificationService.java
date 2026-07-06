package org.nawwa.techmart.service;

import jakarta.ejb.Asynchronous;
import jakarta.ejb.Stateless;

import java.util.logging.Logger;

@Stateless
public class NotificationService {
    private static final Logger LOGGER = Logger.getLogger(NotificationService.class.getName());

    /** Runs on a container-managed worker thread instead of blocking the MDB. */
    @Asynchronous
    public void sendOrderConfirmation(long orderId) {
        LOGGER.info(() -> "Demo notification sent for order " + orderId);
    }
}
