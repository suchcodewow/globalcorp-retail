--liquibase formatted sql

--changeset globalcorp:002-seed-catalog
--comment: The Globalcorp store. Must match Catalog.products in the Kotlin code (an integration test checks this).
INSERT INTO products (sku, name, category, icon, price) VALUES
    ('GC-1001', 'Noise-Cancelling Headphones', 'Electronics', 'headphones', 249.99),
    ('GC-1002', '4K Streaming Stick', 'Electronics', 'tv', 49.99),
    ('GC-1003', 'Smart Watch Series 5', 'Electronics', 'smartwatch', 329.00),
    ('GC-1004', 'Wireless Charging Pad', 'Electronics', 'battery-charging', 29.99),
    ('GC-2001', 'Cast Iron Skillet 12"', 'Home & Kitchen', 'fire', 39.95),
    ('GC-2002', 'Pour-Over Coffee Set', 'Home & Kitchen', 'cup-hot', 54.00),
    ('GC-2003', 'Linen Sheet Set (Queen)', 'Home & Kitchen', 'house-heart', 119.00),
    ('GC-3001', 'Trail Running Shoes', 'Outdoors', 'person-walking', 134.50),
    ('GC-3002', 'Insulated Water Bottle', 'Outdoors', 'droplet', 32.00),
    ('GC-3003', 'Two-Person Tent', 'Outdoors', 'tree', 219.00),
    ('GC-4001', 'Hardcover Notebook 3-Pack', 'Office', 'journal-bookmark', 18.75),
    ('GC-4002', 'Ergonomic Desk Chair', 'Office', 'person-workspace', 289.00);
--rollback DELETE FROM products WHERE sku IN ('GC-1001', 'GC-1002', 'GC-1003', 'GC-1004', 'GC-2001', 'GC-2002', 'GC-2003', 'GC-3001', 'GC-3002', 'GC-3003', 'GC-4001', 'GC-4002');
