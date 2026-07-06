package org.nawwa.techmart.service;

import org.junit.jupiter.api.Test;
import org.nawwa.techmart.error.BusinessException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ShoppingCartBeanTest {
    @Test
    void combinesQuantitiesForTheSameProduct() {
        ShoppingCartBean cart = new ShoppingCartBean();

        cart.add(10L, 1);
        cart.add(10L, 2);

        assertEquals(3, cart.snapshot().get(10L));
    }

    @Test
    void rejectsInvalidQuantity() {
        ShoppingCartBean cart = new ShoppingCartBean();

        assertThrows(BusinessException.class, () -> cart.add(10L, 0));
    }
}
