package co.ranikstore.catalog.service.exception;

public final class DuplicateSkuException extends CatalogDomainException {

    public DuplicateSkuException(String sku) {
        super("Ya existe una variante con el SKU: " + sku);
    }
}
