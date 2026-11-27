package co.ranikstore.catalog.service.exception;

public abstract class CatalogDomainException extends RuntimeException {

    protected CatalogDomainException(String message) {
        super(message);
    }
}
