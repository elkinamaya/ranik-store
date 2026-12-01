CREATE TABLE customer (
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
    name VARCHAR(160) NOT NULL CHECK (length(trim(name)) BETWEEN 1 AND 160),
    phone_normalized VARCHAR(30) NOT NULL CHECK (length(phone_normalized) BETWEEN 7 AND 30),
    phone_display VARCHAR(40) NOT NULL CHECK (length(trim(phone_display)) BETWEEN 1 AND 40),
    email VARCHAR(254) CHECK (email IS NULL OR length(email) <= 254),
    notes TEXT,
    active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0, 1)),
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
);

CREATE INDEX ix_customer_name ON customer (name COLLATE NOCASE);
CREATE INDEX ix_customer_phone_normalized ON customer (phone_normalized);
