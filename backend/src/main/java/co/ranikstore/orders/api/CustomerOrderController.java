package co.ranikstore.orders.api;

import co.ranikstore.catalog.api.dto.response.PageResponse;
import co.ranikstore.orders.api.dto.request.CancelOrderRequest;
import co.ranikstore.orders.api.dto.request.CustomerOrderRequest;
import co.ranikstore.orders.api.dto.response.CustomerOrderDetailResponse;
import co.ranikstore.orders.api.dto.response.CustomerOrderSummaryResponse;
import co.ranikstore.orders.api.dto.response.OrderVariantOptionResponse;
import co.ranikstore.orders.service.CustomerOrderService;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/orders")
public class CustomerOrderController {

    private final CustomerOrderService orders;

    public CustomerOrderController(CustomerOrderService orders) {
        this.orders = orders;
    }

    @PostMapping
    public ResponseEntity<CustomerOrderDetailResponse> create(@Valid @RequestBody CustomerOrderRequest request) {
        String id = orders.create(request.toServiceData());
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/orders/{id}")
                .buildAndExpand(id)
                .toUri();
        return ResponseEntity.created(location).body(orders.getDetail(id));
    }

    @GetMapping
    public PageResponse<CustomerOrderSummaryResponse> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String customerId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "placedAt") String sort,
            @RequestParam(defaultValue = "desc") String direction) {
        Pageable pageable = OrderPageRequest.create(page, size, sort, direction);
        return PageResponse.from(
                orders.list(search, status, customerId, from, to, pageable),
                value -> value);
    }

    @GetMapping("/variants")
    public PageResponse<OrderVariantOptionResponse> listVariants(
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "sku") String sort,
            @RequestParam(defaultValue = "asc") String direction) {
        Pageable pageable = OrderPageRequest.createVariants(page, size, sort, direction);
        return PageResponse.from(orders.listVariantOptions(search, pageable), value -> value);
    }

    @GetMapping("/{id}")
    public CustomerOrderDetailResponse get(@PathVariable String id) {
        return orders.getDetail(id);
    }

    @PutMapping("/{id}")
    public CustomerOrderDetailResponse update(
            @PathVariable String id, @Valid @RequestBody CustomerOrderRequest request) {
        String updatedId = orders.update(id, request.toServiceData());
        return orders.getDetail(updatedId);
    }

    @PostMapping("/{id}/confirm")
    public CustomerOrderDetailResponse confirm(@PathVariable String id) {
        return orders.getDetail(orders.confirm(id));
    }

    @PostMapping("/{id}/cancel")
    public CustomerOrderDetailResponse cancel(
            @PathVariable String id, @Valid @RequestBody CancelOrderRequest request) {
        return orders.getDetail(orders.cancel(id, request.reason()));
    }

    @PostMapping("/{id}/preparation")
    public CustomerOrderDetailResponse startPreparation(@PathVariable String id) {
        return orders.getDetail(orders.startPreparation(id));
    }

    @PostMapping("/{id}/ready-for-shipment")
    public CustomerOrderDetailResponse readyForShipment(@PathVariable String id) {
        return orders.getDetail(orders.markReadyForShipment(id));
    }
}
