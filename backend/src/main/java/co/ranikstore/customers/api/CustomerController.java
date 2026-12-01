package co.ranikstore.customers.api;

import co.ranikstore.catalog.api.dto.response.PageResponse;
import co.ranikstore.customers.api.dto.request.CustomerRequest;
import co.ranikstore.customers.api.dto.request.CustomerStatusRequest;
import co.ranikstore.customers.api.dto.response.CustomerResponse;
import co.ranikstore.customers.persistence.Customer;
import co.ranikstore.customers.service.CustomerService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/customers")
public class CustomerController {

    private final CustomerService customers;

    public CustomerController(CustomerService customers) {
        this.customers = customers;
    }

    @PostMapping
    public ResponseEntity<CustomerResponse> create(@Valid @RequestBody CustomerRequest request) {
        Customer customer = customers.create(request.toServiceData());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(customer.getId())
                .toUri();
        return ResponseEntity.created(location).body(CustomerResponse.from(customer));
    }

    @GetMapping
    public PageResponse<CustomerResponse> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "name") String sort,
            @RequestParam(defaultValue = "asc") String direction) {
        Pageable pageable = CustomerPageRequest.create(page, size, sort, direction);
        Page<Customer> result = customers.list(search, active, pageable);
        return PageResponse.from(result, CustomerResponse::from);
    }

    @GetMapping("/{id}")
    public CustomerResponse getById(@PathVariable String id) {
        return CustomerResponse.from(customers.getById(id));
    }

    @PutMapping("/{id}")
    public CustomerResponse update(
            @PathVariable String id, @Valid @RequestBody CustomerRequest request) {
        return CustomerResponse.from(customers.update(id, request.toServiceData()));
    }

    @PatchMapping("/{id}/status")
    public CustomerResponse setStatus(
            @PathVariable String id, @Valid @RequestBody CustomerStatusRequest request) {
        return CustomerResponse.from(customers.setActive(id, request.active()));
    }
}
