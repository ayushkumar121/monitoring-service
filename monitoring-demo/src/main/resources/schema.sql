CREATE TABLE IF NOT EXISTS demo_items (
    id   INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL UNIQUE
);

-- For OrderController, which shows a transaction's trace: an order, its items one by one, and an error.
CREATE TABLE IF NOT EXISTS demo_orders (
    id       INTEGER PRIMARY KEY,
    customer TEXT NULL
);

CREATE TABLE IF NOT EXISTS demo_order_items (
    id       INTEGER PRIMARY KEY,
    order_id INTEGER NOT NULL REFERENCES demo_orders (id),
    product  TEXT NOT NULL,
    price    INTEGER NOT NULL
);
