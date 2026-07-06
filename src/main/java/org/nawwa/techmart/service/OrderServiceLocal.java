package org.nawwa.techmart.service;

import jakarta.ejb.Local;
import org.nawwa.techmart.model.PurchaseOrder;

import java.util.List;
import java.util.Map;

@Local
public interface OrderServiceLocal {
    PurchaseOrder placeOrder(Map<Long, Integer> cart);
    List<PurchaseOrder> findAll();
}
