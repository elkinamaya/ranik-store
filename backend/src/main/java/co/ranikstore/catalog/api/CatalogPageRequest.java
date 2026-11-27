package co.ranikstore.catalog.api;

import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import co.ranikstore.catalog.service.exception.InvalidCatalogDataException;

final class CatalogPageRequest {

    static final int DEFAULT_SIZE = 20;
    static final int MAX_SIZE = 100;

    private CatalogPageRequest() {
    }

    static Pageable create(int page, int size, String sort, String direction, Set<String> allowedSortFields) {
        if (page < 0) {
            throw new InvalidCatalogDataException("El número de página no puede ser negativo.");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new InvalidCatalogDataException("El tamaño de página debe estar entre 1 y " + MAX_SIZE + ".");
        }
        if (sort == null || !allowedSortFields.contains(sort)) {
            throw new InvalidCatalogDataException("El campo de ordenamiento no está permitido.");
        }
        Sort.Direction sortDirection;
        if ("asc".equalsIgnoreCase(direction)) {
            sortDirection = Sort.Direction.ASC;
        } else if ("desc".equalsIgnoreCase(direction)) {
            sortDirection = Sort.Direction.DESC;
        } else {
            throw new InvalidCatalogDataException("La dirección de ordenamiento debe ser asc o desc.");
        }
        return PageRequest.of(page, size, Sort.by(sortDirection, sort));
    }
}
