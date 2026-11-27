CREATE TRIGGER trg_product_variant_prevent_delete
BEFORE DELETE ON product_variant
FOR EACH ROW
BEGIN
    SELECT RAISE(ABORT, 'product_variant rows cannot be deleted; deactivate instead');
END;

CREATE TRIGGER trg_product_category_name_length_insert
BEFORE INSERT ON product_category
FOR EACH ROW
WHEN length(NEW.name) > 100
BEGIN
    SELECT RAISE(ABORT, 'product_category.name exceeds 100 characters');
END;

CREATE TRIGGER trg_product_category_name_length_update
BEFORE UPDATE OF name ON product_category
FOR EACH ROW
WHEN length(NEW.name) > 100
BEGIN
    SELECT RAISE(ABORT, 'product_category.name exceeds 100 characters');
END;

CREATE TRIGGER trg_product_base_name_length_insert
BEFORE INSERT ON product_base
FOR EACH ROW
WHEN length(NEW.name) > 160
BEGIN
    SELECT RAISE(ABORT, 'product_base.name exceeds 160 characters');
END;

CREATE TRIGGER trg_product_base_name_length_update
BEFORE UPDATE OF name ON product_base
FOR EACH ROW
WHEN length(NEW.name) > 160
BEGIN
    SELECT RAISE(ABORT, 'product_base.name exceeds 160 characters');
END;

CREATE TRIGGER trg_product_variant_sku_length_insert
BEFORE INSERT ON product_variant
FOR EACH ROW
WHEN length(NEW.sku) > 40
BEGIN
    SELECT RAISE(ABORT, 'product_variant.sku exceeds 40 characters');
END;

CREATE TRIGGER trg_product_variant_sku_length_update
BEFORE UPDATE OF sku ON product_variant
FOR EACH ROW
WHEN length(NEW.sku) > 40
BEGIN
    SELECT RAISE(ABORT, 'product_variant.sku exceeds 40 characters');
END;

CREATE TRIGGER trg_product_image_text_lengths_insert
BEFORE INSERT ON product_image
FOR EACH ROW
WHEN length(NEW.relative_path) > 1000
    OR (NEW.original_name IS NOT NULL AND length(NEW.original_name) > 255)
    OR length(NEW.mime_type) > 127
BEGIN
    SELECT RAISE(ABORT, 'product_image text field exceeds its maximum length');
END;

CREATE TRIGGER trg_product_image_text_lengths_update
BEFORE UPDATE OF relative_path, original_name, mime_type ON product_image
FOR EACH ROW
WHEN length(NEW.relative_path) > 1000
    OR (NEW.original_name IS NOT NULL AND length(NEW.original_name) > 255)
    OR length(NEW.mime_type) > 127
BEGIN
    SELECT RAISE(ABORT, 'product_image text field exceeds its maximum length');
END;
