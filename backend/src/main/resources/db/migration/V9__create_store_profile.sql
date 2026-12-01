CREATE TABLE store_profile (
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
    singleton_key INTEGER NOT NULL UNIQUE CHECK (singleton_key = 1),
    commercial_name VARCHAR(160) NOT NULL
        CHECK (length(trim(commercial_name)) BETWEEN 1 AND 160),
    logo_relative_path VARCHAR(100)
        CHECK (
            logo_relative_path IS NULL
            OR (
                length(logo_relative_path) BETWEEN 1 AND 100
                AND logo_relative_path LIKE 'store-logo-%'
                AND instr(logo_relative_path, '/') = 0
                AND instr(logo_relative_path, char(92)) = 0
                AND instr(logo_relative_path, '..') = 0
            )
        ),
    phone VARCHAR(40),
    whatsapp VARCHAR(40),
    address VARCHAR(255),
    city VARCHAR(100),
    department VARCHAR(100),
    receipt_details TEXT,
    currency_code VARCHAR(3) NOT NULL DEFAULT 'COP' CHECK (currency_code = 'COP'),
    timezone VARCHAR(64) NOT NULL DEFAULT 'America/Bogota' CHECK (timezone = 'America/Bogota'),
    date_format VARCHAR(16) NOT NULL DEFAULT 'DD/MM/YYYY'
        CHECK (date_format IN ('DD/MM/YYYY', 'YYYY-MM-DD')),
    updated_at INTEGER NOT NULL
);
