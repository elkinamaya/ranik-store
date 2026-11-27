package co.ranikstore.catalog.service.exception;

public final class CatalogResourceNotFoundException extends CatalogDomainException {

    public CatalogResourceNotFoundException(String resource, String id) {
        super(resource + " no encontrado: " + id);
    }
}
