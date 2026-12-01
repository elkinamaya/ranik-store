package co.ranikstore.inventory.service;

public final class InsufficientAvailableInventoryException extends InventoryDomainException {

    public InsufficientAvailableInventoryException(String variantId) {
        super("No hay disponibilidad suficiente para la variante " + variantId + ".");
    }
}
