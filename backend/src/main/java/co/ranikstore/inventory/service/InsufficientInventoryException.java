package co.ranikstore.inventory.service;

public final class InsufficientInventoryException extends InventoryDomainException {

    public InsufficientInventoryException(String variantId) {
        super("El movimiento produciría existencias negativas para la variante " + variantId + ".");
    }
}
