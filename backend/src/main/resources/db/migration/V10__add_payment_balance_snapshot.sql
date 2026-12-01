ALTER TABLE payment
    ADD COLUMN balance_after_cop INTEGER
        CHECK (balance_after_cop IS NULL OR balance_after_cop >= 0);

CREATE TRIGGER trg_payment_balance_snapshot_immutable
BEFORE UPDATE OF balance_after_cop ON payment
FOR EACH ROW
WHEN NEW.balance_after_cop IS NOT OLD.balance_after_cop
BEGIN
    SELECT RAISE(ABORT, 'payment balance snapshot is immutable');
END;
