CREATE TABLE backup_history (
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
    operation VARCHAR(16) NOT NULL CHECK (operation IN ('LOCAL', 'EXPORT', 'RESTORE')),
    trigger_type VARCHAR(16) NOT NULL CHECK (trigger_type IN ('AUTOMATIC', 'MANUAL')),
    status VARCHAR(16) NOT NULL CHECK (status IN ('IN_PROGRESS', 'SUCCESS', 'FAILED', 'EXPIRED')),
    path VARCHAR(2000) NOT NULL,
    encrypted INTEGER NOT NULL CHECK (encrypted IN (0, 1)),
    checksum VARCHAR(64)
        CHECK (checksum IS NULL OR (length(checksum) = 64 AND checksum NOT GLOB '*[^0-9a-f]*')),
    schema_version VARCHAR(32) NOT NULL,
    started_at INTEGER NOT NULL,
    completed_at INTEGER,
    error_summary VARCHAR(1000)
);

CREATE INDEX ix_backup_history_started_at ON backup_history (started_at DESC);
CREATE INDEX ix_backup_history_automatic_retention
    ON backup_history (trigger_type, operation, status, completed_at DESC);
