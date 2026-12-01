package co.ranikstore.payments.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record VoidPaymentRequest(@NotBlank @Size(max = 1000) String reason) {
}
