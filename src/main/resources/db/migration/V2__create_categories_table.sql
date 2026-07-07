CREATE TABLE categories (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    parent_id BIGINT REFERENCES categories(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Case-insensitive sibling-name uniqueness, split by root vs nested since a plain
-- UNIQUE(parent_id, name) constraint would treat every NULL parent_id as distinct
-- and never actually enforce uniqueness among root-level categories.
CREATE UNIQUE INDEX idx_categories_name_root ON categories (lower(name)) WHERE parent_id IS NULL;
CREATE UNIQUE INDEX idx_categories_name_parent ON categories (parent_id, lower(name)) WHERE parent_id IS NOT NULL;
