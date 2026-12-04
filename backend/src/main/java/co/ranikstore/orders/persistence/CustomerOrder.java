package co.ranikstore.orders.persistence;

import co.ranikstore.catalog.persistence.InstantEpochMillisConverter;
import co.ranikstore.customers.persistence.Customer;
import co.ranikstore.orders.domain.CustomerOrderStatus;
import co.ranikstore.orders.domain.DeliveryMode;
import co.ranikstore.orders.domain.OrderChannel;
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
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "customer_order")
public class CustomerOrder {

    @Id
    @Column(nullable = false, length = 36)
    private String id;

    @Column(name = "order_number", nullable = false, length = 30, unique = true)
    private String orderNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id")
    private Customer customer;

    @Column(name = "buyer_name_snapshot", nullable = false, length = 160)
    private String buyerNameSnapshot;

    @Column(name = "buyer_phone_snapshot", length = 40)
    private String buyerPhoneSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private CustomerOrderStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderChannel channel;

    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_mode", nullable = false, length = 20)
    private DeliveryMode deliveryMode;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "placed_at", nullable = false, columnDefinition = "INTEGER")
    private Instant placedAt;

    @Column(name = "subtotal_cop", nullable = false, columnDefinition = "INTEGER")
    private Long subtotalCop;

    @Column(name = "shipping_cop", nullable = false, columnDefinition = "INTEGER")
    private Long shippingCop;

    @Column(name = "total_cop", nullable = false, columnDefinition = "INTEGER")
    private Long totalCop;

    @Column(name = "recipient_name_snapshot", length = 160)
    private String recipientNameSnapshot;

    @Column(name = "recipient_phone_snapshot", length = 40)
    private String recipientPhoneSnapshot;

    @Column(name = "delivery_address_snapshot", columnDefinition = "TEXT")
    private String deliveryAddressSnapshot;

    @Column(name = "delivery_city_snapshot", length = 160)
    private String deliveryCitySnapshot;

    @Column(name = "delivery_neighborhood_snapshot", length = 160)
    private String deliveryNeighborhoodSnapshot;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "INTEGER")
    private Instant createdAt;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "INTEGER")
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private int version;

    protected CustomerOrder() {
    }

    public CustomerOrder(
            String orderNumber,
            Customer customer,
            String buyerNameSnapshot,
            String buyerPhoneSnapshot,
            CustomerOrderStatus status,
            OrderChannel channel,
            DeliveryMode deliveryMode,
            Long subtotalCop,
            Long shippingCop,
            Long totalCop,
            String recipientNameSnapshot,
            String recipientPhoneSnapshot,
            String deliveryAddressSnapshot,
            String notes) {
        this.orderNumber = orderNumber;
        this.customer = customer;
        this.buyerNameSnapshot = buyerNameSnapshot;
        this.buyerPhoneSnapshot = buyerPhoneSnapshot;
        this.status = status;
        this.channel = channel;
        this.deliveryMode = deliveryMode;
        this.subtotalCop = subtotalCop;
        this.shippingCop = shippingCop;
        this.totalCop = totalCop;
        this.recipientNameSnapshot = recipientNameSnapshot;
        this.recipientPhoneSnapshot = recipientPhoneSnapshot;
        this.deliveryAddressSnapshot = deliveryAddressSnapshot;
        this.notes = notes;
    }

    public CustomerOrder(
            String orderNumber,
            Customer customer,
            String buyerNameSnapshot,
            String buyerPhoneSnapshot,
            CustomerOrderStatus status,
            OrderChannel channel,
            DeliveryMode deliveryMode,
            Long subtotalCop,
            Long shippingCop,
            Long totalCop,
            String recipientNameSnapshot,
            String recipientPhoneSnapshot,
            String deliveryAddressSnapshot,
            String deliveryCitySnapshot,
            String deliveryNeighborhoodSnapshot,
            String notes) {
        this(orderNumber, customer, buyerNameSnapshot, buyerPhoneSnapshot, status, channel, deliveryMode,
                subtotalCop, shippingCop, totalCop, recipientNameSnapshot, recipientPhoneSnapshot,
                deliveryAddressSnapshot, notes);
        this.deliveryCitySnapshot = deliveryCitySnapshot;
        this.deliveryNeighborhoodSnapshot = deliveryNeighborhoodSnapshot;
    }

    @PrePersist
    void beforeInsert() {
        if (id == null) id = UUID.randomUUID().toString();
        Instant now = Instant.now();
        if (placedAt == null) placedAt = now;
        if (createdAt == null) createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void beforeUpdate() {
        updatedAt = Instant.now();
    }

    public String getId() { return id; }
    public String getOrderNumber() { return orderNumber; }
    public Customer getCustomer() { return customer; }
    public String getBuyerNameSnapshot() { return buyerNameSnapshot; }
    public String getBuyerPhoneSnapshot() { return buyerPhoneSnapshot; }
    public CustomerOrderStatus getStatus() { return status; }
    public OrderChannel getChannel() { return channel; }
    public DeliveryMode getDeliveryMode() { return deliveryMode; }
    public Instant getPlacedAt() { return placedAt; }
    public Long getSubtotalCop() { return subtotalCop; }
    public Long getShippingCop() { return shippingCop; }
    public Long getTotalCop() { return totalCop; }
    public String getRecipientNameSnapshot() { return recipientNameSnapshot; }
    public String getRecipientPhoneSnapshot() { return recipientPhoneSnapshot; }
    public String getDeliveryAddressSnapshot() { return deliveryAddressSnapshot; }
    public String getDeliveryCitySnapshot() { return deliveryCitySnapshot; }
    public String getDeliveryNeighborhoodSnapshot() { return deliveryNeighborhoodSnapshot; }
    public String getNotes() { return notes; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public int getVersion() { return version; }

    public void updateContent(
            Customer customer,
            String buyerNameSnapshot,
            String buyerPhoneSnapshot,
            OrderChannel channel,
            DeliveryMode deliveryMode,
            Long subtotalCop,
            Long shippingCop,
            Long totalCop,
            String recipientNameSnapshot,
            String recipientPhoneSnapshot,
            String deliveryAddressSnapshot,
            String notes) {
        this.customer = customer;
        this.buyerNameSnapshot = buyerNameSnapshot;
        this.buyerPhoneSnapshot = buyerPhoneSnapshot;
        this.channel = channel;
        this.deliveryMode = deliveryMode;
        this.subtotalCop = subtotalCop;
        this.shippingCop = shippingCop;
        this.totalCop = totalCop;
        this.recipientNameSnapshot = recipientNameSnapshot;
        this.recipientPhoneSnapshot = recipientPhoneSnapshot;
        this.deliveryAddressSnapshot = deliveryAddressSnapshot;
        this.notes = notes;
    }

    public void updateContent(
            Customer customer,
            String buyerNameSnapshot,
            String buyerPhoneSnapshot,
            OrderChannel channel,
            DeliveryMode deliveryMode,
            Long subtotalCop,
            Long shippingCop,
            Long totalCop,
            String recipientNameSnapshot,
            String recipientPhoneSnapshot,
            String deliveryAddressSnapshot,
            String deliveryCitySnapshot,
            String deliveryNeighborhoodSnapshot,
            String notes) {
        this.updateContent(customer, buyerNameSnapshot, buyerPhoneSnapshot, channel, deliveryMode,
                subtotalCop, shippingCop, totalCop, recipientNameSnapshot, recipientPhoneSnapshot,
                deliveryAddressSnapshot, notes);
        this.deliveryCitySnapshot = deliveryCitySnapshot;
        this.deliveryNeighborhoodSnapshot = deliveryNeighborhoodSnapshot;
    }

    public void setStatus(CustomerOrderStatus status) {
        this.status = status;
    }
}
