package co.ranikstore.orders.persistence;

import co.ranikstore.catalog.persistence.InstantEpochMillisConverter;
import co.ranikstore.orders.domain.CustomerOrderStatus;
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
@Table(name = "order_status_history")
public class OrderStatusHistory {

    @Id
    @Column(nullable = false, length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private CustomerOrder order;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 32)
    private CustomerOrderStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 32)
    private CustomerOrderStatus toStatus;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "occurred_at", nullable = false, columnDefinition = "INTEGER")
    private Instant occurredAt;

    @Column(columnDefinition = "TEXT")
    private String reason;

    @Column(nullable = false, length = 32)
    private String source;

    protected OrderStatusHistory() {
    }

    public OrderStatusHistory(
            CustomerOrder order,
            CustomerOrderStatus fromStatus,
            CustomerOrderStatus toStatus,
            Instant occurredAt,
            String reason,
            String source) {
        this.order = order;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.occurredAt = occurredAt;
        this.reason = reason;
        this.source = source;
    }

    @PrePersist
    void beforeInsert() {
        if (id == null) id = UUID.randomUUID().toString();
        if (occurredAt == null) occurredAt = Instant.now();
    }

    public String getId() { return id; }
    public CustomerOrder getOrder() { return order; }
    public CustomerOrderStatus getFromStatus() { return fromStatus; }
    public CustomerOrderStatus getToStatus() { return toStatus; }
    public Instant getOccurredAt() { return occurredAt; }
    public String getReason() { return reason; }
    public String getSource() { return source; }
}
