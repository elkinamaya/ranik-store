package co.ranikstore.customers.api;

import co.ranikstore.customers.service.exception.InvalidCustomerDataException;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

final class CustomerPageRequest {

    private static final int MAX_SIZE = 100;
    private static final Set<String> SORT_FIELDS = Set.of("name", "createdAt", "updatedAt");

    private CustomerPageRequest() {
    }

    static Pageable create(int page, int size, String sort, String direction) {
        if (page < 0) throw new InvalidCustomerDataException("El número de página no puede ser negativo.");
        if (size < 1 || size > MAX_SIZE) {
            throw new InvalidCustomerDataException("El tamaño de página debe estar entre 1 y " + MAX_SIZE + ".");
        }
        if (!SORT_FIELDS.contains(sort)) {
            throw new InvalidCustomerDataException("El campo de ordenamiento no está permitido.");
        }
        Sort.Direction sortDirection;
        if ("asc".equalsIgnoreCase(direction)) {
            sortDirection = Sort.Direction.ASC;
        } else if ("desc".equalsIgnoreCase(direction)) {
            sortDirection = Sort.Direction.DESC;
        } else {
            throw new InvalidCustomerDataException("La dirección de ordenamiento debe ser asc o desc.");
        }
        Sort stableSort = Sort.by(sortDirection, sort).and(Sort.by(Sort.Direction.ASC, "id"));
        return PageRequest.of(page, size, stableSort);
    }
}
