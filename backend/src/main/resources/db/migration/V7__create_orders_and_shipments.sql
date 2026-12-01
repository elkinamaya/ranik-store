CREATE TABLE customer_order (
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
    order_number VARCHAR(30) NOT NULL UNIQUE CHECK (length(trim(order_number)) BETWEEN 1 AND 30),
    customer_id VARCHAR(36),
    buyer_name_snapshot VARCHAR(160) NOT NULL CHECK (length(trim(buyer_name_snapshot)) BETWEEN 1 AND 160),
    buyer_phone_snapshot VARCHAR(40),
    status VARCHAR(32) NOT NULL CHECK (status IN (
        'RECIBIDO', 'CONFIRMADO', 'EN_PREPARACION', 'LISTO_PARA_ENVIO',
        'ENVIADO', 'ENTREGADO', 'LISTO_PARA_RECOGIDA', 'CANCELADO'
    )),
    channel VARCHAR(20) NOT NULL CHECK (channel IN ('WHATSAPP', 'PRESENCIAL')),
    delivery_mode VARCHAR(20) NOT NULL CHECK (delivery_mode IN ('HOME', 'PICKUP')),
    placed_at INTEGER NOT NULL,
    subtotal_cop INTEGER NOT NULL CHECK (subtotal_cop >= 0),
    shipping_cop INTEGER NOT NULL CHECK (shipping_cop >= 0),
    total_cop INTEGER NOT NULL CHECK (total_cop >= 0 AND total_cop = subtotal_cop + shipping_cop),
    recipient_name_snapshot VARCHAR(160),
    recipient_phone_snapshot VARCHAR(40),
    delivery_address_snapshot TEXT,
    notes TEXT,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    version INTEGER NOT NULL DEFAULT 0,
    CHECK (
        (delivery_mode = 'HOME'
            AND length(trim(coalesce(recipient_name_snapshot, ''))) > 0
            AND length(trim(coalesce(delivery_address_snapshot, ''))) > 0)
        OR
        (delivery_mode = 'PICKUP'
            AND shipping_cop = 0
            AND recipient_name_snapshot IS NULL
            AND recipient_phone_snapshot IS NULL
            AND delivery_address_snapshot IS NULL)
    ),
    CONSTRAINT fk_customer_order_customer
        FOREIGN KEY (customer_id) REFERENCES customer (id) ON DELETE RESTRICT
);

CREATE INDEX ix_customer_order_status_placed_at ON customer_order (status, placed_at DESC);
CREATE INDEX ix_customer_order_customer_placed_at ON customer_order (customer_id, placed_at DESC);

CREATE TABLE order_item (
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
    variant_id VARCHAR(36) NOT NULL,
    line_number INTEGER NOT NULL CHECK (line_number > 0),
    product_name_snapshot VARCHAR(160) NOT NULL CHECK (length(trim(product_name_snapshot)) > 0),
    sku_snapshot VARCHAR(40) NOT NULL CHECK (length(trim(sku_snapshot)) > 0),
    presentation_grams INTEGER NOT NULL CHECK (presentation_grams > 0),
    grind_mode VARCHAR(16) NOT NULL CHECK (grind_mode IN ('GROUND', 'WHOLE_BEAN')),
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    unit_price_cop INTEGER NOT NULL CHECK (unit_price_cop >= 0),
    line_total_cop INTEGER NOT NULL CHECK (line_total_cop >= 0),
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    UNIQUE (order_id, line_number),
    CONSTRAINT fk_order_item_order
        FOREIGN KEY (order_id) REFERENCES customer_order (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_item_variant
        FOREIGN KEY (variant_id) REFERENCES product_variant (id) ON DELETE RESTRICT
);

CREATE INDEX ix_order_item_order ON order_item (order_id, line_number);
CREATE INDEX ix_order_item_variant ON order_item (variant_id);

CREATE TRIGGER trg_order_item_update_before_confirmation
BEFORE UPDATE ON order_item
FOR EACH ROW
WHEN (SELECT status FROM customer_order WHERE id = OLD.order_id) <> 'RECIBIDO'
BEGIN
    SELECT RAISE(ABORT, 'confirmed order items cannot be changed');
END;

CREATE TRIGGER trg_order_item_delete_before_confirmation
BEFORE DELETE ON order_item
FOR EACH ROW
WHEN (SELECT status FROM customer_order WHERE id = OLD.order_id) <> 'RECIBIDO'
BEGIN
    SELECT RAISE(ABORT, 'confirmed order items cannot be deleted');
END;

CREATE TABLE inventory_reservation (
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
    order_item_id VARCHAR(36) NOT NULL UNIQUE,
    variant_id VARCHAR(36) NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    status VARCHAR(16) NOT NULL CHECK (status IN ('RESERVED', 'RELEASED', 'CONSUMED')),
    reserved_at INTEGER NOT NULL,
    released_at INTEGER,
    consumed_at INTEGER,
    CHECK (
        (status = 'RESERVED' AND released_at IS NULL AND consumed_at IS NULL)
        OR (status = 'RELEASED' AND released_at IS NOT NULL AND consumed_at IS NULL)
        OR (status = 'CONSUMED' AND released_at IS NULL AND consumed_at IS NOT NULL)
    ),
    CONSTRAINT fk_inventory_reservation_order_item
        FOREIGN KEY (order_item_id) REFERENCES order_item (id) ON DELETE RESTRICT,
    CONSTRAINT fk_inventory_reservation_variant
        FOREIGN KEY (variant_id) REFERENCES product_variant (id) ON DELETE RESTRICT
);

CREATE INDEX ix_inventory_reservation_variant_status
    ON inventory_reservation (variant_id, status);

CREATE TRIGGER trg_inventory_reservation_valid_transition
BEFORE UPDATE ON inventory_reservation
FOR EACH ROW
WHEN NEW.id <> OLD.id
    OR NEW.order_item_id <> OLD.order_item_id
    OR NEW.variant_id <> OLD.variant_id
    OR NEW.quantity <> OLD.quantity
    OR NEW.reserved_at <> OLD.reserved_at
    OR OLD.status <> 'RESERVED'
    OR NEW.status NOT IN ('RELEASED', 'CONSUMED')
BEGIN
    SELECT RAISE(ABORT, 'inventory reservation transition is invalid');
END;

CREATE TRIGGER trg_inventory_reservation_prevent_delete
BEFORE DELETE ON inventory_reservation
FOR EACH ROW
BEGIN
    SELECT RAISE(ABORT, 'inventory reservations cannot be deleted');
END;

CREATE TABLE order_status_history (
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
    from_status VARCHAR(32) CHECK (from_status IS NULL OR from_status IN (
        'RECIBIDO', 'CONFIRMADO', 'EN_PREPARACION', 'LISTO_PARA_ENVIO',
        'ENVIADO', 'ENTREGADO', 'LISTO_PARA_RECOGIDA', 'CANCELADO'
    )),
    to_status VARCHAR(32) NOT NULL CHECK (to_status IN (
        'RECIBIDO', 'CONFIRMADO', 'EN_PREPARACION', 'LISTO_PARA_ENVIO',
        'ENVIADO', 'ENTREGADO', 'LISTO_PARA_RECOGIDA', 'CANCELADO'
    )),
    occurred_at INTEGER NOT NULL,
    reason TEXT,
    source VARCHAR(32) NOT NULL CHECK (length(trim(source)) > 0),
    CONSTRAINT fk_order_status_history_order
        FOREIGN KEY (order_id) REFERENCES customer_order (id) ON DELETE RESTRICT
);

CREATE INDEX ix_order_status_history_order_occurred_at
    ON order_status_history (order_id, occurred_at);

CREATE TRIGGER trg_order_status_history_prevent_update
BEFORE UPDATE ON order_status_history
FOR EACH ROW
BEGIN
    SELECT RAISE(ABORT, 'order status history is append-only');
END;

CREATE TRIGGER trg_order_status_history_prevent_delete
BEFORE DELETE ON order_status_history
FOR EACH ROW
BEGIN
    SELECT RAISE(ABORT, 'order status history is append-only');
END;

CREATE TABLE shipment (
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
    order_id VARCHAR(36) NOT NULL UNIQUE,
    status VARCHAR(32) NOT NULL CHECK (status IN (
        'PENDING', 'IN_TRANSIT', 'DELIVERED', 'INCIDENT',
        'READY_FOR_PICKUP', 'PICKED_UP', 'CANCELLED'
    )),
    carrier_name VARCHAR(160),
    tracking_number VARCHAR(100),
    shipped_at INTEGER,
    delivered_at INTEGER,
    picked_up_by VARCHAR(160),
    notes TEXT,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    CONSTRAINT fk_shipment_order
        FOREIGN KEY (order_id) REFERENCES customer_order (id) ON DELETE RESTRICT
);

CREATE INDEX ix_shipment_status ON shipment (status);

CREATE TRIGGER trg_shipment_order_immutable
BEFORE UPDATE OF order_id ON shipment
FOR EACH ROW
WHEN NEW.order_id <> OLD.order_id
BEGIN
    SELECT RAISE(ABORT, 'shipment order cannot be changed');
END;

CREATE TRIGGER trg_shipment_prevent_delete
BEFORE DELETE ON shipment
FOR EACH ROW
BEGIN
    SELECT RAISE(ABORT, 'shipments cannot be deleted');
END;
