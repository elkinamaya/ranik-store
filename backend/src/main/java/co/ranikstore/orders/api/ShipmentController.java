package co.ranikstore.orders.api;

import co.ranikstore.orders.api.dto.request.ShipmentDispatchRequest;
import co.ranikstore.orders.api.dto.request.ShipmentIncidentRequest;
import co.ranikstore.orders.api.dto.request.ShipmentPickupRequest;
import co.ranikstore.orders.api.dto.response.ShipmentResponse;
import co.ranikstore.orders.service.CustomerOrderService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/shipments")
public class ShipmentController {

    private final CustomerOrderService orders;

    public ShipmentController(CustomerOrderService orders) {
        this.orders = orders;
    }

    @GetMapping("/{id}")
    public ShipmentResponse get(@PathVariable String id) {
        return orders.requireShipment(id);
    }

    @PostMapping("/{id}/ready-for-pickup")
    public ShipmentResponse readyForPickup(@PathVariable String id) {
        return orders.requireShipment(orders.markReadyForPickup(id));
    }

    @PostMapping("/{id}/dispatch")
    public ShipmentResponse dispatch(
            @PathVariable String id, @Valid @RequestBody ShipmentDispatchRequest request) {
        return orders.requireShipment(orders.dispatch(id, request.toServiceData()));
    }

    @PostMapping("/{id}/deliver")
    public ShipmentResponse deliver(@PathVariable String id) {
        return orders.requireShipment(orders.deliver(id));
    }

    @PostMapping("/{id}/pickup")
    public ShipmentResponse pickUp(
            @PathVariable String id, @Valid @RequestBody ShipmentPickupRequest request) {
        return orders.requireShipment(orders.pickUp(id, request.pickedUpBy()));
    }

    @PostMapping("/{id}/incident")
    public ShipmentResponse reportIncident(
            @PathVariable String id, @Valid @RequestBody ShipmentIncidentRequest request) {
        return orders.requireShipment(orders.reportIncident(id, request.reason()));
    }

    @PostMapping("/{id}/resume")
    public ShipmentResponse resumeAfterIncident(@PathVariable String id) {
        return orders.requireShipment(orders.resumeAfterIncident(id));
    }
}
