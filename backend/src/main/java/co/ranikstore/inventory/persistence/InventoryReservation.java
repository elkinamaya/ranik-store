package co.ranikstore.inventory.persistence;

import co.ranikstore.catalog.persistence.InstantEpochMillisConverter;
import co.ranikstore.catalog.persistence.ProductVariant;
import co.ranikstore.orders.domain.ReservationStatus;
import co.ranikstore.orders.persistence.OrderItem;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "inventory_reservation", uniqueConstraints = {
        @UniqueConstraint(name = "uk_inventory_reservation_order_item", columnNames = "order_item_id")
})
public class InventoryReservation {

    @Id
    @Column(nullable = false, length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_item_id", nullable = false, unique = true)
    private OrderItem orderItem;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "variant_id", nullable = false)
    private ProductVariant variant;

    @Column(nullable = false)
    private int quantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ReservationStatus status;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "reserved_at", nullable = false, columnDefinition = "INTEGER")
    private Instant reservedAt;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "released_at", columnDefinition = "INTEGER")
    private Instant releasedAt;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "consumed_at", columnDefinition = "INTEGER")
    private Instant consumedAt;

    protected InventoryReservation() {
    }

    public InventoryReservation(OrderItem orderItem, ProductVariant variant, int quantity) {
        this.orderItem = orderItem;
        this.variant = variant;
        this.quantity = quantity;
        this.status = ReservationStatus.RESERVED;
    }

    @PrePersist
    void beforeInsert() {
        if (id == null) id = UUID.randomUUID().toString();
        if (reservedAt == null) reservedAt = Instant.now();
    }

    public String getId() { return id; }
    public OrderItem getOrderItem() { return orderItem; }
    public ProductVariant getVariant() { return variant; }
    public int getQuantity() { return quantity; }
    public ReservationStatus getStatus() { return status; }
    public Instant getReservedAt() { return reservedAt; }
    public Instant getReleasedAt() { return releasedAt; }
    public Instant getConsumedAt() { return consumedAt; }

    public void release(Instant at) {
        requireReserved();
        status = ReservationStatus.RELEASED;
        releasedAt = at;
    }

    public void consume(Instant at) {
        requireReserved();
        status = ReservationStatus.CONSUMED;
        consumedAt = at;
    }

    private void requireReserved() {
        if (status != ReservationStatus.RESERVED) {
            throw new IllegalStateException("Solo una reserva activa puede cambiar de estado.");
        }
    }
}
