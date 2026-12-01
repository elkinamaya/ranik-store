package co.ranikstore.inventory.api;

import co.ranikstore.catalog.api.dto.response.PageResponse;
import co.ranikstore.inventory.api.dto.request.InventoryMovementRequest;
import co.ranikstore.inventory.api.dto.response.InventoryMovementResponse;
import co.ranikstore.inventory.api.dto.response.InventoryResponse;
import co.ranikstore.inventory.persistence.InventoryMovement;
import co.ranikstore.inventory.service.InventoryService;
import co.ranikstore.inventory.service.InventoryService.InventoryAvailability;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

    private final InventoryService inventory;

    public InventoryController(InventoryService inventory) {
        this.inventory = inventory;
    }

    @GetMapping
    public PageResponse<InventoryResponse> list(
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "sku") String sort,
            @RequestParam(defaultValue = "asc") String direction) {
        var results = inventory.listInventories(search, InventoryPageRequest.inventory(page, size, sort, direction));
        Map<String, InventoryAvailability> availability = inventory.availabilities(results.getContent());
        return PageResponse.from(results, item -> InventoryResponse.from(
                item, availability.get(item.getVariant().getId())));
    }

    @GetMapping("/variants/{variantId}")
    public InventoryResponse getByVariant(@PathVariable String variantId) {
        var result = inventory.getByVariantId(variantId);
        return InventoryResponse.from(result, inventory.availability(variantId));
    }

    @GetMapping("/variants/{variantId}/movements")
    public PageResponse<InventoryMovementResponse> listMovements(
            @PathVariable String variantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "occurredAt") String sort,
            @RequestParam(defaultValue = "desc") String direction) {
        return PageResponse.from(
                inventory.listMovements(variantId, InventoryPageRequest.movements(page, size, sort, direction)),
                InventoryMovementResponse::from);
    }

    @PostMapping("/variants/{variantId}/movements")
    public ResponseEntity<InventoryMovementResponse> recordMovement(
            @PathVariable String variantId,
            @Valid @RequestBody InventoryMovementRequest request) {
        InventoryMovement movement = inventory.recordMovement(
                variantId,
                request.type(),
                request.quantity(),
                request.reason(),
                request.notes(),
                request.referenceType(),
                request.referenceId());
        return ResponseEntity.status(201).body(InventoryMovementResponse.from(movement));
    }
}
