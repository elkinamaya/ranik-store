CREATE TABLE sample_parent (
    id VARCHAR(36) PRIMARY KEY,
    name VARCHAR(200) NOT NULL UNIQUE
);

CREATE TABLE sample_record (
    id VARCHAR(36) PRIMARY KEY,
    parent_id VARCHAR(36) NOT NULL,
    label VARCHAR(200) NOT NULL,
    quantity BIGINT NOT NULL CHECK (quantity >= 0),
    CONSTRAINT uq_sample_record_parent_label UNIQUE (parent_id, label),
    CONSTRAINT fk_sample_record_parent
        FOREIGN KEY (parent_id) REFERENCES sample_parent (id) ON DELETE RESTRICT
);
