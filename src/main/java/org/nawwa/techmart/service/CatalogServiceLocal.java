package org.nawwa.techmart.service;

import jakarta.ejb.Local;
import org.nawwa.techmart.model.Product;

import java.math.BigDecimal;
import java.util.List;

@Local
public interface CatalogServiceLocal {
    List<Product> findAll();
    Product find(long id);
    Product create(String name, String description, BigDecimal price, int stockQuantity);
    long count();
}
