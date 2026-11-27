CREATE TABLE product_category (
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
    name VARCHAR(100) NOT NULL
        CHECK (length(trim(name)) > 0),
    name_key VARCHAR(100) NOT NULL,
    description VARCHAR(500),
    active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0, 1)),
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    CONSTRAINT uq_product_category_name_key UNIQUE (name_key)
);

CREATE TABLE product_base (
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
    category_id VARCHAR(36) NOT NULL,
    name VARCHAR(160) NOT NULL CHECK (length(trim(name)) > 0),
    description VARCHAR(2000),
    origin VARCHAR(160),
    region VARCHAR(160),
    variety VARCHAR(160),
    process VARCHAR(160),
    flavor_notes VARCHAR(1000),
    roast_profile VARCHAR(500),
    active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0, 1)),
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    CONSTRAINT fk_product_base_category
        FOREIGN KEY (category_id) REFERENCES product_category (id) ON DELETE RESTRICT
);

CREATE INDEX ix_product_base_category_id ON product_base (category_id);
CREATE INDEX ix_product_base_name ON product_base (name COLLATE NOCASE);

CREATE TABLE product_variant (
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
    base_product_id VARCHAR(36) NOT NULL,
    sku VARCHAR(40) COLLATE NOCASE NOT NULL CHECK (length(trim(sku)) > 0),
    presentation_grams INTEGER NOT NULL CHECK (presentation_grams > 0),
    grind_mode VARCHAR(16) NOT NULL CHECK (grind_mode IN ('GROUND', 'WHOLE_BEAN')),
    price_cop INTEGER NOT NULL CHECK (price_cop >= 0),
    minimum_stock INTEGER NOT NULL DEFAULT 0 CHECK (minimum_stock >= 0),
    active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0, 1)),
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    CONSTRAINT uq_product_variant_sku UNIQUE (sku),
    CONSTRAINT fk_product_variant_base
        FOREIGN KEY (base_product_id) REFERENCES product_base (id) ON DELETE RESTRICT
);

CREATE INDEX ix_product_variant_base_product_id ON product_variant (base_product_id);

CREATE TABLE product_image (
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
    base_product_id VARCHAR(36) NOT NULL,
    relative_path VARCHAR(1000) NOT NULL
        CHECK (
            length(trim(relative_path)) > 0
            AND substr(relative_path, 1, 1) NOT IN ('/', char(92))
            AND instr(relative_path, ':') = 0
            AND instr('/' || replace(relative_path, char(92), '/') || '/', '/../') = 0
            AND instr('/' || replace(relative_path, char(92), '/') || '/', '/./') = 0
        ),
    original_name VARCHAR(255),
    mime_type VARCHAR(127) NOT NULL CHECK (mime_type LIKE 'image/%'),
    is_primary INTEGER NOT NULL DEFAULT 0 CHECK (is_primary IN (0, 1)),
    display_order INTEGER NOT NULL DEFAULT 0 CHECK (display_order >= 0),
    created_at INTEGER NOT NULL,
    CONSTRAINT fk_product_image_base
        FOREIGN KEY (base_product_id) REFERENCES product_base (id) ON DELETE RESTRICT
);

CREATE INDEX ix_product_image_base_product_id ON product_image (base_product_id);
CREATE UNIQUE INDEX ux_product_image_one_primary_per_base
    ON product_image (base_product_id)
    WHERE is_primary = 1;
