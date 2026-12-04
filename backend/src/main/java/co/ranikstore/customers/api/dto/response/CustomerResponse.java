package co.ranikstore.customers.api.dto.response;

import co.ranikstore.customers.persistence.Customer;
import java.time.Instant;

public record CustomerResponse(
        String id,
        String name,
        String phoneDisplay,
        String email,
        String notes,
        String address,
        String city,
        String neighborhood,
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
                customer.getAddress(),
                customer.getCity(),
                customer.getNeighborhood(),
                customer.isActive(),
                customer.getCreatedAt(),
                customer.getUpdatedAt());
    }
}
