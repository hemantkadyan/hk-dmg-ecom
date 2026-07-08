CREATE TABLE orders (
    id BIGSERIAL PRIMARY KEY,
    customer_id BIGINT NOT NULL,
    status VARCHAR(30) NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL UNIQUE,
    shipping_address VARCHAR(1000) NOT NULL,
    subtotal NUMERIC(12,2) NOT NULL,
    total_discount NUMERIC(12,2) NOT NULL,
    coupon_discount NUMERIC(12,2) NOT NULL,
    applied_coupon_code VARCHAR(50),
    total_tax NUMERIC(12,2) NOT NULL,
    grand_total NUMERIC(12,2) NOT NULL,
    payment_id BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE order_items (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES orders(id),
    product_id BIGINT NOT NULL,
    product_name VARCHAR(255) NOT NULL,
    product_sku VARCHAR(100) NOT NULL,
    quantity INTEGER NOT NULL,
    unit_price NUMERIC(12,2) NOT NULL,
    line_discount NUMERIC(12,2) NOT NULL,
    applied_discount_name VARCHAR(255),
    line_tax NUMERIC(12,2) NOT NULL,
    line_total NUMERIC(12,2) NOT NULL
);

CREATE TABLE order_item_allocations (
    id BIGSERIAL PRIMARY KEY,
    order_item_id BIGINT NOT NULL REFERENCES order_items(id),
    warehouse_id BIGINT NOT NULL,
    quantity INTEGER NOT NULL
);

CREATE INDEX idx_orders_customer_id ON orders (customer_id);
CREATE INDEX idx_order_items_order_id ON order_items (order_id);
CREATE INDEX idx_order_item_allocations_order_item_id ON order_item_allocations (order_item_id);
