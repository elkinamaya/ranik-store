CREATE TABLE payment (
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
    order_id VARCHAR(36) NOT NULL,
    method VARCHAR(16) NOT NULL CHECK (method IN ('CASH', 'TRANSFER', 'NEQUI', 'OTHER')),
    method_label VARCHAR(120),
    amount_received_cop INTEGER NOT NULL CHECK (amount_received_cop > 0),
    received_at INTEGER NOT NULL,
    reference VARCHAR(255),
    status VARCHAR(16) NOT NULL CHECK (status IN ('RECEIVED', 'VOIDED')),
    void_reason TEXT,
    voided_at INTEGER,
    notes TEXT,
    created_at INTEGER NOT NULL,
    version INTEGER NOT NULL DEFAULT 0,
    CHECK (
        (method = 'OTHER' AND length(trim(coalesce(method_label, ''))) BETWEEN 1 AND 120)
        OR (method <> 'OTHER' AND method_label IS NULL)
    ),
    CHECK (
        (status = 'RECEIVED' AND void_reason IS NULL AND voided_at IS NULL)
        OR (status = 'VOIDED'
            AND length(trim(coalesce(void_reason, ''))) > 0
            AND voided_at IS NOT NULL)
    ),
    CONSTRAINT fk_payment_order
        FOREIGN KEY (order_id) REFERENCES customer_order (id) ON DELETE RESTRICT
);

CREATE INDEX ix_payment_order_received_at ON payment (order_id, received_at DESC);

CREATE TRIGGER trg_payment_valid_void_transition
BEFORE UPDATE ON payment
FOR EACH ROW
WHEN NEW.id <> OLD.id
    OR NEW.order_id <> OLD.order_id
    OR NEW.method <> OLD.method
    OR NEW.method_label IS NOT OLD.method_label
    OR NEW.amount_received_cop <> OLD.amount_received_cop
    OR NEW.received_at <> OLD.received_at
    OR NEW.reference IS NOT OLD.reference
    OR NEW.notes IS NOT OLD.notes
    OR NEW.created_at <> OLD.created_at
    OR OLD.status <> 'RECEIVED'
    OR NEW.status <> 'VOIDED'
    OR NEW.version <> OLD.version + 1
BEGIN
    SELECT RAISE(ABORT, 'payment transition is invalid');
END;

CREATE TRIGGER trg_payment_prevent_delete
BEFORE DELETE ON payment
FOR EACH ROW
BEGIN
    SELECT RAISE(ABORT, 'payments cannot be deleted');
END;
