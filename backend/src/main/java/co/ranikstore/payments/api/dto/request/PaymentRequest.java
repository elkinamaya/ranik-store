package co.ranikstore.payments.api.dto.request;

import co.ranikstore.payments.service.PaymentService.PaymentData;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record PaymentRequest(
        @NotNull
        @Pattern(regexp = "CASH|TRANSFER|NEQUI|OTHER")
        String method,
        @Size(max = 120) String methodLabel,
        @NotNull @Positive Long amountReceivedCop,
        @Size(max = 255) String reference,
        @Size(max = 4000) String notes) {

    public PaymentData toServiceData() {
        return new PaymentData(method, methodLabel, amountReceivedCop, reference, notes);
    }
}
