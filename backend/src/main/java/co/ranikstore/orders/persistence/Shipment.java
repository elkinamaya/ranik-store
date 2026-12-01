package co.ranikstore.orders.persistence;

import co.ranikstore.catalog.persistence.InstantEpochMillisConverter;
import co.ranikstore.orders.domain.ShipmentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "shipment")
public class Shipment {

    @Id
    @Column(nullable = false, length = 36)
    private String id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private CustomerOrder order;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ShipmentStatus status;

    @Column(name = "carrier_name", length = 160)
    private String carrierName;

    @Column(name = "tracking_number", length = 100)
    private String trackingNumber;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "shipped_at", columnDefinition = "INTEGER")
    private Instant shippedAt;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "delivered_at", columnDefinition = "INTEGER")
    private Instant deliveredAt;

    @Column(name = "picked_up_by", length = 160)
    private String pickedUpBy;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "INTEGER")
    private Instant createdAt;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "INTEGER")
    private Instant updatedAt;

    protected Shipment() {
    }

    public Shipment(CustomerOrder order, ShipmentStatus status) {
        this.order = order;
        this.status = status;
    }

    @PrePersist
    void beforeInsert() {
        if (id == null) id = UUID.randomUUID().toString();
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void beforeUpdate() {
        updatedAt = Instant.now();
    }

    public String getId() { return id; }
    public CustomerOrder getOrder() { return order; }
    public ShipmentStatus getStatus() { return status; }
    public String getCarrierName() { return carrierName; }
    public String getTrackingNumber() { return trackingNumber; }
    public Instant getShippedAt() { return shippedAt; }
    public Instant getDeliveredAt() { return deliveredAt; }
    public String getPickedUpBy() { return pickedUpBy; }
    public String getNotes() { return notes; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void setStatus(ShipmentStatus status) { this.status = status; }
    public void setCarrierName(String carrierName) { this.carrierName = carrierName; }
    public void setTrackingNumber(String trackingNumber) { this.trackingNumber = trackingNumber; }
    public void setShippedAt(Instant shippedAt) { this.shippedAt = shippedAt; }
    public void setDeliveredAt(Instant deliveredAt) { this.deliveredAt = deliveredAt; }
    public void setPickedUpBy(String pickedUpBy) { this.pickedUpBy = pickedUpBy; }
    public void setNotes(String notes) { this.notes = notes; }
}
