package co.ranikstore.payments.api;

import co.ranikstore.catalog.api.dto.response.PageResponse;
import co.ranikstore.payments.api.dto.request.PaymentRequest;
import co.ranikstore.payments.api.dto.request.VoidPaymentRequest;
import co.ranikstore.payments.api.dto.response.PaymentResponse;
import co.ranikstore.payments.service.PaymentService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
public class PaymentController {

    private final PaymentService payments;

    public PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    @PostMapping("/api/orders/{orderId}/payments")
    public ResponseEntity<PaymentResponse> register(
            @PathVariable String orderId, @Valid @RequestBody PaymentRequest request) {
        String id = payments.register(orderId, request.toServiceData());
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/payments/{id}")
                .buildAndExpand(id)
                .toUri();
        return ResponseEntity.created(location).body(PaymentResponse.from(payments.get(id).payment()));
    }

    @GetMapping("/api/orders/{orderId}/payments")
    public PageResponse<PaymentResponse> listForOrder(
            @PathVariable String orderId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "receivedAt") String sort,
            @RequestParam(defaultValue = "desc") String direction) {
        Pageable pageable = PaymentPageRequest.create(page, size, sort, direction);
        return PageResponse.from(payments.listForOrder(orderId, pageable), PaymentResponse::from);
    }

    @GetMapping("/api/payments/{paymentId}")
    public PaymentResponse get(@PathVariable String paymentId) {
        return PaymentResponse.from(payments.get(paymentId).payment());
    }

    @PostMapping("/api/payments/{paymentId}/void")
    public PaymentResponse voidPayment(
            @PathVariable String paymentId, @Valid @RequestBody VoidPaymentRequest request) {
        return PaymentResponse.from(payments.get(payments.voidPayment(paymentId, request.reason())).payment());
    }
}
