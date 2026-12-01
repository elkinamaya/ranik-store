package co.ranikstore.inventory.persistence;

import co.ranikstore.catalog.persistence.ProductVariant;
import co.ranikstore.catalog.persistence.InstantEpochMillisConverter;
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
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "inventory_movement")
public class InventoryMovement {

    @Id
    @Column(nullable = false, length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "variant_id", nullable = false)
    private ProductVariant variant;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private InventoryMovementType type;

    @Column(nullable = false)
    private Integer quantity;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "occurred_at", nullable = false, columnDefinition = "INTEGER")
    private Instant occurredAt;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(name = "reference_type", columnDefinition = "TEXT")
    private String referenceType;

    @Column(name = "reference_id", length = 36)
    private String referenceId;

    @Column(name = "balance_after", nullable = false)
    private Integer balanceAfter;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "INTEGER")
    private Instant createdAt;

    protected InventoryMovement() {
    }

    public InventoryMovement(
            ProductVariant variant,
            InventoryMovementType type,
            Integer quantity,
            Instant occurredAt,
            String reason,
            String notes,
            String referenceType,
            String referenceId,
            Integer balanceAfter) {
        this.variant = variant;
        this.type = type;
        this.quantity = quantity;
        this.occurredAt = occurredAt;
        this.reason = reason;
        this.notes = notes;
        this.referenceType = referenceType;
        this.referenceId = referenceId;
        this.balanceAfter = balanceAfter;
    }

    @PrePersist
    void beforeInsert() {
        if (id == null) id = UUID.randomUUID().toString();
        Instant now = Instant.now();
        if (occurredAt == null) occurredAt = now;
        if (createdAt == null) createdAt = now;
    }

    public String getId() {
        return id;
    }

    public ProductVariant getVariant() {
        return variant;
    }

    public InventoryMovementType getType() {
        return type;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public String getReason() {
        return reason;
    }

    public String getNotes() {
        return notes;
    }

    public String getReferenceType() {
        return referenceType;
    }

    public String getReferenceId() {
        return referenceId;
    }

    public Integer getBalanceAfter() {
        return balanceAfter;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
