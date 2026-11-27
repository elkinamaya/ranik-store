package co.ranikstore.catalog.persistence;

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
@Table(name = "product_variant")
public class ProductVariant {

    public enum GrindMode {
        GROUND,
        WHOLE_BEAN
    }

    @Id
    @Column(nullable = false, length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "base_product_id", nullable = false)
    private ProductBase baseProduct;

    @Column(nullable = false, length = 40, unique = true)
    private String sku;

    @Column(name = "presentation_grams", nullable = false)
    private int presentationGrams;

    @Enumerated(EnumType.STRING)
    @Column(name = "grind_mode", nullable = false, length = 16)
    private GrindMode grindMode;

    @Column(name = "price_cop", nullable = false, columnDefinition = "INTEGER")
    private Long priceCop;

    @Column(name = "minimum_stock", nullable = false)
    private int minimumStock;

    @Column(nullable = false)
    private boolean active = true;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "INTEGER")
    private Instant createdAt;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "INTEGER")
    private Instant updatedAt;

    protected ProductVariant() {
    }

    public ProductVariant(
            ProductBase baseProduct,
            String sku,
            int presentationGrams,
            GrindMode grindMode,
            Long priceCop,
            int minimumStock) {
        this.baseProduct = baseProduct;
        this.sku = sku;
        this.presentationGrams = presentationGrams;
        this.grindMode = grindMode;
        this.priceCop = priceCop;
        this.minimumStock = minimumStock;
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

    public String getId() {
        return id;
    }

    public ProductBase getBaseProduct() {
        return baseProduct;
    }

    public void setBaseProduct(ProductBase baseProduct) {
        this.baseProduct = baseProduct;
    }

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public int getPresentationGrams() {
        return presentationGrams;
    }

    public void setPresentationGrams(int presentationGrams) {
        this.presentationGrams = presentationGrams;
    }

    public GrindMode getGrindMode() {
        return grindMode;
    }

    public void setGrindMode(GrindMode grindMode) {
        this.grindMode = grindMode;
    }

    public Long getPriceCop() {
        return priceCop;
    }

    public void setPriceCop(Long priceCop) {
        this.priceCop = priceCop;
    }

    public int getMinimumStock() {
        return minimumStock;
    }

    public void setMinimumStock(int minimumStock) {
        this.minimumStock = minimumStock;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
