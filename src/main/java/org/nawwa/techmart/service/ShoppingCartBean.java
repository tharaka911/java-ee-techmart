package org.nawwa.techmart.service;

import jakarta.ejb.Remove;
import jakarta.ejb.Stateful;
import org.nawwa.techmart.error.BusinessException;
import org.nawwa.techmart.error.BusinessException.ErrorType;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A stateful bean keeps one shopper's cart between HTTP requests.
 */
@Stateful
public class ShoppingCartBean implements Serializable {
    private final Map<Long, Integer> quantities = new LinkedHashMap<>();

    public void add(long productId, int quantity) {
        if (quantity < 1) {
            throw new BusinessException(ErrorType.VALIDATION, "Quantity must be at least 1");
        }
        quantities.merge(productId, quantity, Integer::sum);
    }

    public void remove(long productId) {
        quantities.remove(productId);
    }

    public Map<Long, Integer> snapshot() {
        return Map.copyOf(quantities);
    }

    public void clear() {
        quantities.clear();
    }

    @Remove
    public void close() {
        quantities.clear();
    }
}
