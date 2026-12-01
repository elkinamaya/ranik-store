package co.ranikstore.customers.api.dto.response;

import co.ranikstore.customers.persistence.Customer;
import java.time.Instant;

public record CustomerResponse(
        String id,
        String name,
        String phoneDisplay,
        String email,
        String notes,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {

    public static CustomerResponse from(Customer customer) {
        return new CustomerResponse(
                customer.getId(),
                customer.getName(),
                customer.getPhoneDisplay(),
                customer.getEmail(),
                customer.getNotes(),
                customer.isActive(),
                customer.getCreatedAt(),
                customer.getUpdatedAt());
    }
}
