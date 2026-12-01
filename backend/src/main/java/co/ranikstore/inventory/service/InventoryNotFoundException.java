package co.ranikstore.inventory.service;

public final class InventoryNotFoundException extends InventoryDomainException {

    public InventoryNotFoundException(String variantId) {
        super("No existe inventario para la variante " + variantId + ".");
    }
}
