package co.ranikstore.payments.api;

import co.ranikstore.payments.service.exception.InvalidPaymentDataException;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

final class PaymentPageRequest {

    private static final int MAX_SIZE = 100;
    private static final Set<String> SORT_FIELDS = Set.of("receivedAt", "amountReceivedCop", "method");

    private PaymentPageRequest() {
    }

    static Pageable create(int page, int size, String sort, String direction) {
        if (page < 0) throw new InvalidPaymentDataException("El número de página no puede ser negativo.");
        if (size < 1 || size > MAX_SIZE) {
            throw new InvalidPaymentDataException("El tamaño de página debe estar entre 1 y " + MAX_SIZE + ".");
        }
        if (!SORT_FIELDS.contains(sort)) {
            throw new InvalidPaymentDataException("El campo de ordenamiento no está permitido.");
        }
        Sort.Direction sortDirection;
        if ("asc".equalsIgnoreCase(direction)) {
            sortDirection = Sort.Direction.ASC;
        } else if ("desc".equalsIgnoreCase(direction)) {
            sortDirection = Sort.Direction.DESC;
        } else {
            throw new InvalidPaymentDataException("La dirección de ordenamiento debe ser asc o desc.");
        }
        return PageRequest.of(page, size, Sort.by(sortDirection, sort).and(Sort.by(Sort.Direction.DESC, "id")));
    }
}
