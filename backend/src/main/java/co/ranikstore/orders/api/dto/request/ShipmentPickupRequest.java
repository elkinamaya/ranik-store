package co.ranikstore.orders.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ShipmentPickupRequest(@NotBlank @Size(max = 160) String pickedUpBy) {
}
