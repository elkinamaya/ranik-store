DROP TRIGGER trg_inventory_movement_prevent_update;
DROP TRIGGER trg_inventory_movement_prevent_delete;
DROP INDEX ix_inventory_movement_variant_occurred_at;
DROP INDEX ix_inventory_movement_type_occurred_at;

ALTER TABLE inventory_movement RENAME TO inventory_movement_before_sale_out;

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
    type VARCHAR(32) NOT NULL
        CHECK (type IN ('RECEIPT', 'ADJUSTMENT_IN', 'SALE_OUT', 'ADJUSTMENT_OUT', 'DAMAGE_OUT')),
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

INSERT INTO inventory_movement (
    id, variant_id, type, quantity, occurred_at, reason, notes,
    reference_type, reference_id, balance_after, created_at
)
SELECT
    id, variant_id, type, quantity, occurred_at, reason, notes,
    reference_type, reference_id, balance_after, created_at
FROM inventory_movement_before_sale_out;

DROP TABLE inventory_movement_before_sale_out;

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
