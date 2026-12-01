package co.ranikstore.inventory.service;

public final class InvalidInventoryMovementException extends InventoryDomainException {

    public InvalidInventoryMovementException(String message) {
        super(message);
    }
}
