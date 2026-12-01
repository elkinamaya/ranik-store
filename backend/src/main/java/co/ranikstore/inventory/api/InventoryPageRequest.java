package co.ranikstore.inventory.api;

import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import co.ranikstore.inventory.service.InvalidInventoryMovementException;

final class InventoryPageRequest {

    private static final int MAX_SIZE = 100;
    private static final Map<String, String> INVENTORY_SORT_FIELDS = Map.of(
            "sku", "variant.sku",
            "quantityOnHand", "quantityOnHand",
            "updatedAt", "updatedAt");
    private static final Map<String, String> MOVEMENT_SORT_FIELDS = Map.of(
            "occurredAt", "occurredAt",
            "type", "type",
            "quantity", "quantity");

    private InventoryPageRequest() {
    }

    static Pageable inventory(int page, int size, String sort, String direction) {
        return create(page, size, sort, direction, INVENTORY_SORT_FIELDS);
    }

    static Pageable movements(int page, int size, String sort, String direction) {
        return create(page, size, sort, direction, MOVEMENT_SORT_FIELDS);
    }

    private static Pageable create(int page, int size, String sort, String direction, Map<String, String> allowedSortFields) {
        if (page < 0) {
            throw new InvalidInventoryMovementException("El número de página no puede ser negativo.");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new InvalidInventoryMovementException("El tamaño de página debe estar entre 1 y " + MAX_SIZE + ".");
        }
        String property = allowedSortFields.get(sort);
        if (property == null) {
            throw new InvalidInventoryMovementException("El campo de ordenamiento no está permitido.");
        }

        Sort.Direction sortDirection;
        if ("asc".equalsIgnoreCase(direction)) {
            sortDirection = Sort.Direction.ASC;
        } else if ("desc".equalsIgnoreCase(direction)) {
            sortDirection = Sort.Direction.DESC;
        } else {
            throw new InvalidInventoryMovementException("La dirección de ordenamiento debe ser asc o desc.");
        }
        return PageRequest.of(page, size, Sort.by(sortDirection, property));
    }
}
