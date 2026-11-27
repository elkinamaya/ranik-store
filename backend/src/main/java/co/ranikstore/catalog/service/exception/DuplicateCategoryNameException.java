package co.ranikstore.catalog.service.exception;

public final class DuplicateCategoryNameException extends CatalogDomainException {

    public DuplicateCategoryNameException(String name) {
        super("Ya existe una categoría con el nombre: " + name);
    }
}
