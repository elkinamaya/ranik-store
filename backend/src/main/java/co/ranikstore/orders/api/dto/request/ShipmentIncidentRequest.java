package co.ranikstore.orders.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ShipmentIncidentRequest(@NotBlank @Size(max = 1000) String reason) {
}
