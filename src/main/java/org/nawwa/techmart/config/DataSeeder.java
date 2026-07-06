package org.nawwa.techmart.config;

import jakarta.annotation.PostConstruct;
import jakarta.ejb.EJB;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;
import org.nawwa.techmart.service.CatalogServiceLocal;
import org.nawwa.techmart.security.UserServiceLocal;

import java.math.BigDecimal;

/**
 * Adds a small demo catalog when the application starts with an empty database.
 *
 * {@code @Singleton} tells GlassFish to create only one DataSeeder instance.
 * {@code @Startup} tells GlassFish to create it during application deployment,
 * instead of waiting until another component requests it.
 *
 * This approach is intentionally simple for the assignment. Production systems
 * normally manage database structure and seed data with tools such as Flyway or
 * Liquibase.
 */
@Singleton
@Startup
public class DataSeeder {
    // GlassFish injects the stateless catalog EJB; no manual JNDI lookup is needed.
    @EJB
    private CatalogServiceLocal catalogService;

    // This second EJB manages application users and hashes their passwords.
    @EJB
    private UserServiceLocal userService;

    /**
     * Runs once after GlassFish creates this bean and completes dependency injection.
     *
     * Existing products remain in PostgreSQL after a redeployment. Checking the
     * product count prevents the same demo products from being inserted repeatedly.
     * If the database or products table cannot be accessed, this method fails fast
     * and deployment stops instead of starting an unusable application.
     */
    @PostConstruct
    public void seed() {
        if (catalogService.count() == 0) {
            catalogService.create("Laptop", "14-inch developer laptop", new BigDecimal("1250.00"), 15);
            catalogService.create("Mechanical Keyboard", "Simple wired keyboard", new BigDecimal("85.00"), 30);
            catalogService.create("USB-C Monitor", "27-inch 4K display", new BigDecimal("420.00"), 12);
        }

        // database/schema.sql creates app_users. Seed one login only when that
        // table contains no users, so redeployment never duplicates it.
        if (userService.count() == 0) {
            userService.register("demo", "demo@techmart.local", "demo1234".toCharArray());
        }
    }
}
