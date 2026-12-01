package co.ranikstore.orders.persistence;

import co.ranikstore.catalog.persistence.InstantEpochMillisConverter;
import co.ranikstore.catalog.persistence.ProductVariant;
import co.ranikstore.catalog.persistence.ProductVariant.GrindMode;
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
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "order_item")
public class OrderItem {

    @Id
    @Column(nullable = false, length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private CustomerOrder order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "variant_id", nullable = false)
    private ProductVariant variant;

    @Column(name = "line_number", nullable = false)
    private int lineNumber;

    @Column(name = "product_name_snapshot", nullable = false, length = 160)
    private String productNameSnapshot;

    @Column(name = "sku_snapshot", nullable = false, length = 40)
    private String skuSnapshot;

    @Column(name = "presentation_grams", nullable = false)
    private int presentationGrams;

    @Enumerated(EnumType.STRING)
    @Column(name = "grind_mode", nullable = false, length = 16)
    private GrindMode grindMode;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "unit_price_cop", nullable = false, columnDefinition = "INTEGER")
    private Long unitPriceCop;

    @Column(name = "line_total_cop", nullable = false, columnDefinition = "INTEGER")
    private Long lineTotalCop;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "INTEGER")
    private Instant createdAt;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "INTEGER")
    private Instant updatedAt;

    protected OrderItem() {
    }

    public OrderItem(
            CustomerOrder order,
            ProductVariant variant,
            int lineNumber,
            String productNameSnapshot,
            String skuSnapshot,
            int presentationGrams,
            GrindMode grindMode,
            int quantity,
            Long unitPriceCop,
            Long lineTotalCop) {
        this.order = order;
        this.variant = variant;
        this.lineNumber = lineNumber;
        this.productNameSnapshot = productNameSnapshot;
        this.skuSnapshot = skuSnapshot;
        this.presentationGrams = presentationGrams;
        this.grindMode = grindMode;
        this.quantity = quantity;
        this.unitPriceCop = unitPriceCop;
        this.lineTotalCop = lineTotalCop;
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
    public ProductVariant getVariant() { return variant; }
    public int getLineNumber() { return lineNumber; }
    public String getProductNameSnapshot() { return productNameSnapshot; }
    public String getSkuSnapshot() { return skuSnapshot; }
    public int getPresentationGrams() { return presentationGrams; }
    public GrindMode getGrindMode() { return grindMode; }
    public int getQuantity() { return quantity; }
    public Long getUnitPriceCop() { return unitPriceCop; }
    public Long getLineTotalCop() { return lineTotalCop; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
