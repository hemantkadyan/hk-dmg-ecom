CREATE TABLE return_requests (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES orders(id),
    customer_id BIGINT NOT NULL,
    status VARCHAR(30) NOT NULL,
    reason VARCHAR(1000),
    decided_by VARCHAR(255),
    decided_at TIMESTAMPTZ,
    received_at TIMESTAMPTZ,
    refund_amount NUMERIC(12,2),
    refunded_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE return_items (
    id BIGSERIAL PRIMARY KEY,
    return_request_id BIGINT NOT NULL REFERENCES return_requests(id),
    product_id BIGINT NOT NULL,
    quantity INTEGER NOT NULL
);

CREATE INDEX idx_return_requests_order_id ON return_requests (order_id);
CREATE INDEX idx_return_requests_customer_id ON return_requests (customer_id);
CREATE INDEX idx_return_items_return_request_id ON return_items (return_request_id);
