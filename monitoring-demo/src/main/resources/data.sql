INSERT OR IGNORE INTO demo_items (name) VALUES
    ('alpha'),
    ('beta'),
    ('gamma');

-- Order 3 has no customer, so GET /orders/3 fails with a NullPointerException.
INSERT OR IGNORE INTO demo_orders (id, customer) VALUES
    (1, 'asha'),
    (2, 'ravi'),
    (3, NULL);
INSERT OR IGNORE INTO demo_order_items (id, order_id, product, price) VALUES
    (1, 1, 'product-1', 107),
    (2, 1, 'product-2', 114),
    (3, 1, 'product-3', 121),
    (4, 1, 'product-4', 128),
    (5, 1, 'product-5', 135),
    (6, 1, 'product-6', 142),
    (7, 1, 'product-7', 149),
    (8, 1, 'product-8', 156),
    (9, 1, 'product-9', 163),
    (10, 1, 'product-10', 170),
    (11, 1, 'product-11', 177),
    (12, 1, 'product-12', 184),
    (13, 2, 'product-13', 191),
    (14, 2, 'product-14', 198),
    (15, 2, 'product-15', 205),
    (16, 3, 'product-16', 212),
    (17, 3, 'product-17', 219);
