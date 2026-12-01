CREATE TABLE inventory (
    id VARCHAR(36) NOT NULL PRIMARY KEY
        CHECK (
            length(id) = 36
            AND id = lower(id)
            AND substr(id, 9, 1) = '-'
            AND substr(id, 14, 1) = '-'
            AND substr(id, 19, 1) = '-'
            AND substr(id, 24, 1) = '-'
            AND length(replace(id, '-', '')) = 32
            AND id NOT GLOB '*[^0-9a-f-]*'
        ),
    variant_id VARCHAR(36) NOT NULL UNIQUE,
    quantity_on_hand INTEGER NOT NULL DEFAULT 0 CHECK (quantity_on_hand >= 0),
    updated_at INTEGER NOT NULL,
    CONSTRAINT fk_inventory_variant
        FOREIGN KEY (variant_id) REFERENCES product_variant (id) ON DELETE RESTRICT
);

INSERT INTO inventory (id, variant_id, quantity_on_hand, updated_at)
SELECT
    lower(
        hex(randomblob(4)) || '-'
        || hex(randomblob(2)) || '-4'
        || substr(hex(randomblob(2)), 2) || '-'
        || substr('89ab', (abs(random()) % 4) + 1, 1)
        || substr(hex(randomblob(2)), 2) || '-'
        || hex(randomblob(6))
    ),
    product_variant.id,
    0,
    CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER)
FROM product_variant;

CREATE TRIGGER trg_inventory_prevent_delete
BEFORE DELETE ON inventory
FOR EACH ROW
BEGIN
    SELECT RAISE(ABORT, 'inventory rows cannot be deleted');
END;

CREATE TRIGGER trg_inventory_variant_immutable
BEFORE UPDATE OF variant_id ON inventory
FOR EACH ROW
WHEN NEW.variant_id <> OLD.variant_id
BEGIN
    SELECT RAISE(ABORT, 'inventory variant cannot be changed');
END;

CREATE TABLE inventory_movement (
    id VARCHAR(36) NOT NULL PRIMARY KEY
        CHECK (
            length(id) = 36
            AND id = lower(id)
            AND substr(id, 9, 1) = '-'
            AND substr(id, 14, 1) = '-'
            AND substr(id, 19, 1) = '-'
            AND substr(id, 24, 1) = '-'
            AND length(replace(id, '-', '')) = 32
            AND id NOT GLOB '*[^0-9a-f-]*'
        ),
    variant_id VARCHAR(36) NOT NULL,
    type VARCHAR(32) NOT NULL CHECK (type IN ('RECEIPT', 'ADJUSTMENT_IN', 'ADJUSTMENT_OUT', 'DAMAGE_OUT')),
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    occurred_at INTEGER NOT NULL,
    reason TEXT NOT NULL CHECK (length(trim(reason)) > 0),
    notes TEXT,
    reference_type TEXT,
    reference_id VARCHAR(36)
        CHECK (
            reference_id IS NULL
            OR (
                length(reference_id) = 36
                AND reference_id = lower(reference_id)
                AND substr(reference_id, 9, 1) = '-'
                AND substr(reference_id, 14, 1) = '-'
                AND substr(reference_id, 19, 1) = '-'
                AND substr(reference_id, 24, 1) = '-'
                AND length(replace(reference_id, '-', '')) = 32
                AND reference_id NOT GLOB '*[^0-9a-f-]*'
            )
        ),
    balance_after INTEGER NOT NULL CHECK (balance_after >= 0),
    created_at INTEGER NOT NULL,
    CONSTRAINT fk_inventory_movement_variant
        FOREIGN KEY (variant_id) REFERENCES product_variant (id) ON DELETE RESTRICT
);

CREATE INDEX ix_inventory_movement_variant_occurred_at
    ON inventory_movement (variant_id, occurred_at DESC);
CREATE INDEX ix_inventory_movement_type_occurred_at
    ON inventory_movement (type, occurred_at DESC);

CREATE TRIGGER trg_inventory_movement_prevent_update
BEFORE UPDATE ON inventory_movement
FOR EACH ROW
BEGIN
    SELECT RAISE(ABORT, 'inventory movements are append-only');
END;

CREATE TRIGGER trg_inventory_movement_prevent_delete
BEFORE DELETE ON inventory_movement
FOR EACH ROW
BEGIN
    SELECT RAISE(ABORT, 'inventory movements are append-only');
END;
