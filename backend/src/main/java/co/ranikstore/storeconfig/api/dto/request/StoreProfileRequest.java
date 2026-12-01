package co.ranikstore.storeconfig.api.dto.request;

import co.ranikstore.storeconfig.domain.StoreDateFormat;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record StoreProfileRequest(
        @NotBlank @Size(max = 160) String commercialName,
        @Size(max = 40) String phone,
        @Size(max = 40) String whatsapp,
        @Size(max = 255) String address,
        @Size(max = 100) String city,
        @Size(max = 100) String department,
        @Size(max = 4000) String receiptDetails,
        @NotBlank @Pattern(regexp = "DD/MM/YYYY|YYYY-MM-DD") String dateFormat) {
}
