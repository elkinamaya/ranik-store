package co.ranikstore.customers.api.dto.request;

import co.ranikstore.customers.service.CustomerService.CustomerData;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CustomerRequest(
        @NotBlank @Size(max = 160) String name,
        @NotBlank @Size(max = 40)
                @Pattern(regexp = "(?U)(?=.{7,40}$)\\+?[0-9][0-9\\s().-]*")
                String phone,
        @Email @Size(max = 254) String email,
        String notes) {

    public CustomerData toServiceData() {
        return new CustomerData(name, phone, email, notes);
    }
}
