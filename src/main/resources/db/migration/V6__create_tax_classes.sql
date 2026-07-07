CREATE TABLE tax_classes (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    rate NUMERIC(5,4) NOT NULL CHECK (rate >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX idx_tax_classes_name ON tax_classes (lower(name));

-- Owned by the Pricing module: references categories.id as a plain foreign key value
-- (no JPA relationship) so Catalog stays decoupled from Pricing, mirroring how
-- InventoryItem references product/warehouse ids.
CREATE TABLE category_tax_assignments (
    category_id BIGINT PRIMARY KEY REFERENCES categories(id),
    tax_class_id BIGINT NOT NULL REFERENCES tax_classes(id)
);
