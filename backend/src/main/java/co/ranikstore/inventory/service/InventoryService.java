package co.ranikstore.inventory.service;

import co.ranikstore.catalog.persistence.ProductVariant;
import co.ranikstore.inventory.persistence.Inventory;
import co.ranikstore.inventory.persistence.InventoryMovement;
import co.ranikstore.inventory.persistence.InventoryMovementRepository;
import co.ranikstore.inventory.persistence.InventoryMovementType;
import co.ranikstore.inventory.persistence.InventoryReservationRepository;
import co.ranikstore.inventory.persistence.InventoryRepository;
import co.ranikstore.orders.domain.ReservationStatus;
import java.util.List;
import java.util.Locale;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

@Service
public class InventoryService {

    private final InventoryRepository inventories;
    private final InventoryMovementRepository movements;
    private final InventoryReservationRepository reservations;
    private final JdbcTemplate jdbc;

    public InventoryService(
            InventoryRepository inventories,
            InventoryMovementRepository movements,
            InventoryReservationRepository reservations,
            JdbcTemplate jdbc) {
        this.inventories = inventories;
        this.movements = movements;
        this.reservations = reservations;
        this.jdbc = jdbc;
    }

    @Transactional
    public Inventory initializeForVariant(ProductVariant variant) {
        if (variant == null || variant.getId() == null) {
            throw new InvalidInventoryMovementException("La variante es obligatoria para inicializar inventario.");
        }
        if (inventories.existsByVariant_Id(variant.getId())) {
            throw new InvalidInventoryMovementException("La variante ya tiene un registro de inventario.");
        }
        return inventories.saveAndFlush(new Inventory(variant));
    }

    @Transactional(readOnly = true)
    public Inventory getByVariantId(String variantId) {
        String id = requireUuid(variantId);
        return inventories.findByVariant_Id(id).orElseThrow(() -> new InventoryNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public Page<Inventory> listInventories(String search, Pageable pageable) {
        if (search == null || search.isBlank()) return inventories.findAll(pageable);
        String normalized = search.strip().toLowerCase(Locale.ROOT);
        if (normalized.length() > 160) {
            throw new InvalidInventoryMovementException("La búsqueda no puede superar 160 caracteres.");
        }
        String pattern = "%" + normalized
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_") + "%";
        Specification<Inventory> specification = (root, query, builder) -> {
            var variant = root.join("variant");
            var product = variant.join("baseProduct");
            return builder.or(
                    builder.like(builder.lower(variant.get("sku")), pattern, '\\'),
                    builder.like(builder.lower(product.get("name")), pattern, '\\'));
        };
        return inventories.findAll(specification, pageable);
    }

    @Transactional(readOnly = true)
    public Page<Inventory> listInventories(Pageable pageable) {
        return inventories.findAll(pageable);
    }

    @Transactional(readOnly = true)
    public List<InventoryMovement> listMovements(String variantId) {
        String id = requireUuid(variantId);
        if (!inventories.existsByVariant_Id(id)) throw new InventoryNotFoundException(id);
        return movements.findAllByVariant_IdOrderByOccurredAtDesc(id);
    }

    @Transactional(readOnly = true)
    public Page<InventoryMovement> listMovements(String variantId, Pageable pageable) {
        String id = requireUuid(variantId);
        if (!inventories.existsByVariant_Id(id)) throw new InventoryNotFoundException(id);
        return movements.findAllByVariant_Id(id, pageable);
    }

    @Transactional
    public InventoryMovement recordMovement(
            String variantId,
            InventoryMovementType type,
            Integer quantity,
            String reason,
            String notes,
            String referenceType,
            String referenceId) {
        if (type == InventoryMovementType.SALE_OUT) {
            throw new InvalidInventoryMovementException("SALE_OUT solo se registra al despachar un pedido.");
        }
        return applyMovement(variantId, type, quantity, reason, notes, referenceType, referenceId);
    }

    @Transactional
    public InventoryMovement recordSaleMovement(
            String variantId, Integer quantity, String orderId, String reason) {
        return applyMovement(variantId, InventoryMovementType.SALE_OUT, quantity, reason, null, "ORDER", orderId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void assertReservable(String variantId, int quantity) {
        String id = requireUuid(variantId);
        if (quantity <= 0) throw new InvalidInventoryMovementException("La reserva debe ser mayor que cero.");
        lockInventory(id);
        Inventory inventory = inventories.findByVariant_Id(id)
                .orElseThrow(() -> new InventoryNotFoundException(id));
        long reserved = reservedQuantity(id);
        if (quantity > inventory.getQuantityOnHand() - reserved) {
            throw new InsufficientAvailableInventoryException(id);
        }
    }

    @Transactional(readOnly = true)
    public InventoryAvailability availability(String variantId) {
        String id = requireUuid(variantId);
        Inventory inventory = inventories.findByVariant_Id(id)
                .orElseThrow(() -> new InventoryNotFoundException(id));
        long reserved = reservedQuantity(id);
        long available = inventory.getQuantityOnHand() - reserved;
        if (available < 0) throw new IllegalStateException("Las reservas superan las existencias físicas.");
        return new InventoryAvailability(inventory.getQuantityOnHand(), reserved, available);
    }

    @Transactional(readOnly = true)
    public Map<String, InventoryAvailability> availabilities(List<Inventory> inventoryRecords) {
        if (inventoryRecords.isEmpty()) return Map.of();
        List<String> variantIds = inventoryRecords.stream()
                .map(record -> record.getVariant().getId())
                .toList();
        Map<String, Long> reservedByVariant = new HashMap<>();
        for (InventoryReservationRepository.ReservedQuantity total :
                reservations.sumQuantitiesByVariantIdsAndStatus(variantIds, ReservationStatus.RESERVED)) {
            reservedByVariant.put(total.getVariantId(), total.getQuantity());
        }

        Map<String, InventoryAvailability> result = new HashMap<>();
        for (Inventory record : inventoryRecords) {
            String variantId = record.getVariant().getId();
            long physical = record.getQuantityOnHand();
            long reserved = reservedByVariant.getOrDefault(variantId, 0L);
            long available = physical - reserved;
            if (available < 0) throw new IllegalStateException("Las reservas superan las existencias físicas.");
            result.put(variantId, new InventoryAvailability(physical, reserved, available));
        }
        return result;
    }

    private InventoryMovement applyMovement(
            String variantId,
            InventoryMovementType type,
            Integer quantity,
            String reason,
            String notes,
            String referenceType,
            String referenceId) {
        String id = requireUuid(variantId);
        if (type == null) throw new InvalidInventoryMovementException("El tipo de movimiento es obligatorio.");
        if (quantity == null || quantity <= 0) {
            throw new InvalidInventoryMovementException("La cantidad del movimiento debe ser mayor que cero.");
        }
        if (type == InventoryMovementType.SALE_OUT && (orderReferenceId(referenceId) == null)) {
            throw new InvalidInventoryMovementException("El despacho debe referenciar un pedido válido.");
        }
        if (reason == null || reason.isBlank()) {
            throw new InvalidInventoryMovementException("El motivo del movimiento es obligatorio.");
        }
        if (referenceId != null && !referenceId.isBlank()) referenceId = requireUuid(referenceId);
        else referenceId = null;
        if (notes != null && notes.isBlank()) notes = null;
        if (referenceType != null && referenceType.isBlank()) referenceType = null;

        lockInventory(id);
        Inventory inventory = inventories.findByVariant_Id(id)
                .orElseThrow(() -> new InventoryNotFoundException(id));
        long balance = inventory.getQuantityOnHand();
        long newBalance = switch (type) {
            case RECEIPT, ADJUSTMENT_IN -> balance + quantity;
            case SALE_OUT, ADJUSTMENT_OUT, DAMAGE_OUT -> balance - quantity;
        };
        if (newBalance < 0) throw new InsufficientInventoryException(id);
        if (newBalance > Integer.MAX_VALUE) {
            throw new InvalidInventoryMovementException("El saldo excede el máximo de existencias admitido.");
        }
        if (type != InventoryMovementType.SALE_OUT && newBalance < reservedQuantity(id)) {
            throw new InsufficientAvailableInventoryException(id);
        }

        inventory.setQuantityOnHand((int) newBalance);
        inventories.saveAndFlush(inventory);

        InventoryMovement movement = new InventoryMovement(
                inventory.getVariant(), type, quantity, null, reason.strip(), notes,
                referenceType, referenceId, (int) newBalance);
        return movements.saveAndFlush(movement);
    }

    private String orderReferenceId(String referenceId) {
        if (referenceId == null || referenceId.isBlank()) return null;
        try {
            return requireUuid(referenceId);
        } catch (InvalidInventoryMovementException invalid) {
            return null;
        }
    }

    private long reservedQuantity(String variantId) {
        Long quantity = reservations.sumQuantityByVariantAndStatus(variantId, ReservationStatus.RESERVED);
        return quantity == null ? 0 : quantity;
    }

    private void lockInventory(String variantId) {
        if (jdbc.update(
                "UPDATE inventory SET quantity_on_hand = quantity_on_hand WHERE variant_id = ?", variantId) == 0) {
            throw new InventoryNotFoundException(variantId);
        }
    }

    public record InventoryAvailability(long physical, long reserved, long available) {
    }

    private String requireUuid(String value) {
        if (value == null) throw new InvalidInventoryMovementException("El identificador UUID es obligatorio.");
        try {
            String canonical = UUID.fromString(value).toString();
            if (!canonical.equals(value)) throw new IllegalArgumentException("UUID no canónico");
            return canonical;
        } catch (IllegalArgumentException exception) {
            throw new InvalidInventoryMovementException("El identificador debe ser un UUID canónico de 36 caracteres.");
        }
    }
}
