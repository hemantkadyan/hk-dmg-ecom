CREATE TABLE fulfillment_assignments (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES orders(id),
    warehouse_id BIGINT NOT NULL,
    status VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE shipments (
    id BIGSERIAL PRIMARY KEY,
    fulfillment_assignment_id BIGINT NOT NULL REFERENCES fulfillment_assignments(id),
    tracking_number VARCHAR(100) NOT NULL,
    shipped_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_fulfillment_assignments_order_id ON fulfillment_assignments (order_id);
CREATE INDEX idx_fulfillment_assignments_warehouse_id ON fulfillment_assignments (warehouse_id);
CREATE INDEX idx_shipments_fulfillment_assignment_id ON shipments (fulfillment_assignment_id);
