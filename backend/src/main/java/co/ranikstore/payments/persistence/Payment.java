package co.ranikstore.payments.persistence;

import co.ranikstore.catalog.persistence.InstantEpochMillisConverter;
import co.ranikstore.orders.persistence.CustomerOrder;
import co.ranikstore.payments.domain.PaymentMethod;
import co.ranikstore.payments.domain.PaymentStatus;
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
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment")
public class Payment {

    @Id
    @Column(nullable = false, length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private CustomerOrder order;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PaymentMethod method;

    @Column(name = "method_label", length = 120)
    private String methodLabel;

    @Column(name = "amount_received_cop", nullable = false, columnDefinition = "INTEGER")
    private Long amountReceivedCop;

    @Column(name = "balance_after_cop", columnDefinition = "INTEGER")
    private Long balanceAfterCop;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "received_at", nullable = false, columnDefinition = "INTEGER")
    private Instant receivedAt;

    @Column(length = 255)
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PaymentStatus status;

    @Column(name = "void_reason", columnDefinition = "TEXT")
    private String voidReason;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "voided_at", columnDefinition = "INTEGER")
    private Instant voidedAt;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "INTEGER")
    private Instant createdAt;

    @Version
    @Column(nullable = false)
    private int version;

    protected Payment() {
    }

    public Payment(
            CustomerOrder order,
            PaymentMethod method,
            String methodLabel,
            Long amountReceivedCop,
            Long balanceAfterCop,
            Instant receivedAt,
            String reference,
            String notes) {
        this.order = order;
        this.method = method;
        this.methodLabel = methodLabel;
        this.amountReceivedCop = amountReceivedCop;
        this.balanceAfterCop = balanceAfterCop;
        this.receivedAt = receivedAt;
        this.reference = reference;
        this.notes = notes;
        this.status = PaymentStatus.RECEIVED;
    }

    @PrePersist
    void beforeInsert() {
        if (id == null) id = UUID.randomUUID().toString();
        if (receivedAt == null) receivedAt = Instant.now();
        if (createdAt == null) createdAt = Instant.now();
    }

    public String getId() { return id; }
    public CustomerOrder getOrder() { return order; }
    public PaymentMethod getMethod() { return method; }
    public String getMethodLabel() { return methodLabel; }
    public Long getAmountReceivedCop() { return amountReceivedCop; }
    public Long getBalanceAfterCop() { return balanceAfterCop; }
    public Instant getReceivedAt() { return receivedAt; }
    public String getReference() { return reference; }
    public PaymentStatus getStatus() { return status; }
    public String getVoidReason() { return voidReason; }
    public Instant getVoidedAt() { return voidedAt; }
    public String getNotes() { return notes; }
    public Instant getCreatedAt() { return createdAt; }
    public int getVersion() { return version; }

    public void voidPayment(String reason, Instant at) {
        status = PaymentStatus.VOIDED;
        voidReason = reason;
        voidedAt = at;
    }
}
