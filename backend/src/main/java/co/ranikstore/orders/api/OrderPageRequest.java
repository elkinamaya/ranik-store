package co.ranikstore.orders.api;

import co.ranikstore.orders.service.exception.InvalidOrderDataException;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

final class OrderPageRequest {

    private static final int MAX_SIZE = 100;
    private static final Set<String> ORDER_SORT_FIELDS = Set.of("placedAt", "orderNumber", "status", "totalCop");
    private static final Set<String> VARIANT_SORT_FIELDS = Set.of("sku", "presentationGrams", "priceCop");

    private OrderPageRequest() {
    }

    static Pageable create(int page, int size, String sort, String direction) {
        return create(page, size, sort, direction, ORDER_SORT_FIELDS);
    }

    static Pageable createVariants(int page, int size, String sort, String direction) {
        return create(page, size, sort, direction, VARIANT_SORT_FIELDS);
    }

    private static Pageable create(int page, int size, String sort, String direction, Set<String> sortFields) {
        if (page < 0) throw new InvalidOrderDataException("El número de página no puede ser negativo.");
        if (size < 1 || size > MAX_SIZE) {
            throw new InvalidOrderDataException("El tamaño de página debe estar entre 1 y " + MAX_SIZE + ".");
        }
        if (!sortFields.contains(sort)) {
            throw new InvalidOrderDataException("El campo de ordenamiento no está permitido.");
        }
        Sort.Direction sortDirection;
        if ("asc".equalsIgnoreCase(direction)) {
            sortDirection = Sort.Direction.ASC;
        } else if ("desc".equalsIgnoreCase(direction)) {
            sortDirection = Sort.Direction.DESC;
        } else {
            throw new InvalidOrderDataException("La dirección de ordenamiento debe ser asc o desc.");
        }
        return PageRequest.of(
                page,
                size,
                Sort.by(sortDirection, sort).and(Sort.by(Sort.Direction.DESC, "id")));
    }
}
