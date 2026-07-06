-- TechMart PostgreSQL schema
--
-- Run this file once after creating the techmart database. CREATE IF NOT EXISTS
-- makes rerunning the script safe for this assignment project.

CREATE TABLE IF NOT EXISTS products (
                                        id BIGSERIAL PRIMARY KEY,
                                        name VARCHAR(255) NOT NULL,
    description VARCHAR(255),
    price NUMERIC(19, 2) NOT NULL,
    stockquantity INTEGER NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
    );

CREATE TABLE IF NOT EXISTS purchase_orders (
                                               id BIGSERIAL PRIMARY KEY,
                                               status VARCHAR(30) NOT NULL,
    total NUMERIC(19, 2) NOT NULL,
    createdat TIMESTAMP NOT NULL
    );

CREATE TABLE IF NOT EXISTS order_items (
                                           id BIGSERIAL PRIMARY KEY,
                                           order_id BIGINT NOT NULL,
                                           productid BIGINT NOT NULL,
                                           productname VARCHAR(255) NOT NULL,
    quantity INTEGER NOT NULL,
    unitprice NUMERIC(19, 2) NOT NULL,
    subtotal NUMERIC(19, 2) NOT NULL
    );

CREATE TABLE IF NOT EXISTS app_users (
                                         id BIGSERIAL PRIMARY KEY,
                                         username VARCHAR(50) NOT NULL,
    email VARCHAR(150) NOT NULL,
    password_hash VARCHAR(512) NOT NULL,
    password_salt VARCHAR(128) NOT NULL,
    role VARCHAR(30) NOT NULL
    );

-- PostgreSQL indexes enforce unique usernames and email addresses.
CREATE UNIQUE INDEX IF NOT EXISTS uk_app_users_username
    ON app_users (username);

CREATE UNIQUE INDEX IF NOT EXISTS uk_app_users_email
    ON app_users (email);

-- PostgreSQL does not support ADD CONSTRAINT IF NOT EXISTS, so check the
-- catalog before adding the order-items foreign key.
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'fk_order_items_order_id'
    ) THEN
ALTER TABLE order_items
    ADD CONSTRAINT fk_order_items_order_id
        FOREIGN KEY (order_id) REFERENCES purchase_orders (id);
END IF;
END
$$;
