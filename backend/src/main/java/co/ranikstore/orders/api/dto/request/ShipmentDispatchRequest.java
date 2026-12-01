package co.ranikstore.orders.api.dto.request;

import jakarta.validation.constraints.Size;

public record ShipmentDispatchRequest(
        @Size(max = 160) String carrierName,
        @Size(max = 100) String trackingNumber,
        @Size(max = 1000) String notes) {

    public co.ranikstore.orders.service.CustomerOrderService.ShipmentDispatchData toServiceData() {
        return new co.ranikstore.orders.service.CustomerOrderService.ShipmentDispatchData(
                carrierName, trackingNumber, notes);
    }
}
