package co.ranikstore.catalog.service.exception;

public final class CatalogOperationNotAllowedException extends CatalogDomainException {

    public CatalogOperationNotAllowedException(String message) {
        super(message);
    }
}
