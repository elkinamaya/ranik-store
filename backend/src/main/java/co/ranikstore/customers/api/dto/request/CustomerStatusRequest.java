package co.ranikstore.customers.api.dto.request;

import jakarta.validation.constraints.NotNull;

public record CustomerStatusRequest(@NotNull Boolean active) {
}
