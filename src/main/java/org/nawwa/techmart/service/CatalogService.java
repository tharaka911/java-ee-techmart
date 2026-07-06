package org.nawwa.techmart.service;

import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.nawwa.techmart.model.Product;
import org.nawwa.techmart.error.BusinessException;
import org.nawwa.techmart.error.BusinessException.ErrorType;

import java.math.BigDecimal;
import java.util.List;

/**
 * Stateless beans are suitable for short, independent database operations.
 * GlassFish can pool bean instances and serve many users efficiently.
 */
@Stateless(name = "CatalogService")
public class CatalogService implements CatalogServiceLocal {
    @PersistenceContext(unitName = "techmartPU")
    private EntityManager entityManager;

    @Override
    public List<Product> findAll() {
        return entityManager.createQuery("SELECT p FROM Product p ORDER BY p.id", Product.class)
                .getResultList();
    }

    @Override
    public Product find(long id) {
        Product product = entityManager.find(Product.class, id);
        if (product == null) {
            throw new BusinessException(ErrorType.NOT_FOUND, "Product " + id + " does not exist");
        }
        return product;
    }

    @Override
    public Product create(String name, String description, BigDecimal price, int stockQuantity) {
        if (name == null || name.isBlank()) {
            throw new BusinessException(ErrorType.VALIDATION, "Product name is required");
        }
        if (price == null || price.signum() < 0 || stockQuantity < 0) {
            throw new BusinessException(ErrorType.VALIDATION, "Price and stock cannot be negative");
        }

        Product product = new Product(name.trim(), description, price, stockQuantity);
        entityManager.persist(product);
        return product;
    }

    @Override
    public long count() {
        return entityManager.createQuery("SELECT COUNT(p) FROM Product p", Long.class)
                .getSingleResult();
    }
}
