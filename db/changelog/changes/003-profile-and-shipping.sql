--liquibase formatted sql

--changeset globalcorp:003-customer-profiles
--comment: One shipping address and fake card per customer, generated the first time the profile is read.
--comment: Only the last four digits of the card are stored; there is no full card number anywhere.
CREATE TABLE customer_profiles (
    username         VARCHAR(64)  PRIMARY KEY REFERENCES customers (username),
    ship_full_name   VARCHAR(100) NOT NULL,
    ship_line1       VARCHAR(100) NOT NULL,
    ship_line2       VARCHAR(100) NOT NULL DEFAULT '',
    ship_city        VARCHAR(100) NOT NULL,
    ship_state       VARCHAR(100) NOT NULL,
    ship_postal_code VARCHAR(10)  NOT NULL,
    ship_country     VARCHAR(100) NOT NULL,
    card_brand       VARCHAR(16)  NOT NULL,
    card_last4       CHAR(4)      NOT NULL,
    card_exp_month   SMALLINT     NOT NULL CHECK (card_exp_month BETWEEN 1 AND 12),
    card_exp_year    SMALLINT     NOT NULL,
    card_holder      VARCHAR(100) NOT NULL
);
--rollback DROP TABLE customer_profiles;

--changeset globalcorp:003-orders-ship-to
--comment: The address an order shipped to, as a JSON snapshot. Null for orders placed before this change.
ALTER TABLE orders ADD COLUMN ship_to JSONB;
--rollback ALTER TABLE orders DROP COLUMN ship_to;
