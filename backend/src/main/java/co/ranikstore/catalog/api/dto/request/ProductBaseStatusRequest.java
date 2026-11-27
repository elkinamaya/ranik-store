package co.ranikstore.catalog.api.dto.request;

import jakarta.validation.constraints.NotNull;

public record ProductBaseStatusRequest(@NotNull Boolean active) {
}
