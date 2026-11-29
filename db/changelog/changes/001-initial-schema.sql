--liquibase formatted sql

--changeset globalcorp:001-customers
--comment: One row per username the first time any retail endpoint sees it.
CREATE TABLE customers (
    username   VARCHAR(64) PRIMARY KEY,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
--rollback DROP TABLE customers;

--changeset globalcorp:001-products
CREATE TABLE products (
    sku      VARCHAR(16)   PRIMARY KEY,
    name     VARCHAR(100)  NOT NULL,
    category VARCHAR(40)   NOT NULL,
    icon     VARCHAR(40)   NOT NULL,
    price    NUMERIC(10,2) NOT NULL CHECK (price > 0),
    active   BOOLEAN       NOT NULL DEFAULT TRUE
);
--rollback DROP TABLE products;

--changeset globalcorp:001-orders
--comment: seq preserves insertion order for "newest first" within the same placed date.
CREATE TABLE orders (
    seq          BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id           UUID          NOT NULL UNIQUE,
    username     VARCHAR(64)   NOT NULL REFERENCES customers (username),
    order_number VARCHAR(16)   NOT NULL,
    placed_date  DATE          NOT NULL,
    status       VARCHAR(16)   NOT NULL CHECK (status IN ('PROCESSING', 'SHIPPED', 'DELIVERED', 'RETURNED')),
    total        NUMERIC(12,2) NOT NULL CHECK (total >= 0),
    CONSTRAINT ux_orders_user_number UNIQUE (username, order_number)
);
CREATE INDEX ix_orders_user_date ON orders (username, placed_date DESC, seq DESC);
--rollback DROP TABLE orders;

--changeset globalcorp:001-order-items
--comment: Order lines are snapshots: name and unit_price are copied at order time, and sku deliberately
--comment: has no foreign key to products, so discontinuing a product (or rolling back the catalog seed)
--comment: never rewrites or blocks order history.
CREATE TABLE order_items (
    order_id   UUID          NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    line_no    INT           NOT NULL,
    sku        VARCHAR(16)   NOT NULL,
    name       VARCHAR(100)  NOT NULL,
    quantity   INT           NOT NULL CHECK (quantity BETWEEN 1 AND 99),
    unit_price NUMERIC(10,2) NOT NULL,
    PRIMARY KEY (order_id, line_no)
);
--rollback DROP TABLE order_items;
