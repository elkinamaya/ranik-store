package co.ranikstore.catalog.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "product_image")
public class ProductImage {

    @Id
    @Column(nullable = false, length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "base_product_id", nullable = false)
    private ProductBase baseProduct;

    @Column(name = "relative_path", nullable = false, length = 1000)
    private String relativePath;

    @Column(name = "original_name", length = 255)
    private String originalName;

    @Column(name = "mime_type", nullable = false, length = 127)
    private String mimeType;

    @Column(name = "is_primary", nullable = false)
    private boolean primary;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "INTEGER")
    private Instant createdAt;

    protected ProductImage() {
    }

    public ProductImage(
            ProductBase baseProduct,
            String relativePath,
            String originalName,
            String mimeType,
            boolean primary,
            int displayOrder) {
        this.baseProduct = baseProduct;
        this.relativePath = relativePath;
        this.originalName = originalName;
        this.mimeType = mimeType;
        this.primary = primary;
        this.displayOrder = displayOrder;
    }

    @PrePersist
    void beforeInsert() {
        if (!isSafeRelativePath(relativePath)) {
            throw new IllegalArgumentException("La ruta de imagen debe ser relativa y no contener traversal.");
        }
        if (id == null) id = UUID.randomUUID().toString();
        if (createdAt == null) createdAt = Instant.now();
    }

    static boolean isSafeRelativePath(String path) {
        if (path == null || path.isBlank() || path.indexOf('\0') >= 0) return false;
        String normalized = path.replace('\\', '/');
        if (normalized.startsWith("/") || normalized.matches("^[A-Za-z]:.*")) return false;
        for (String segment : normalized.split("/", -1)) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) return false;
        }
        return true;
    }

    public String getId() {
        return id;
    }

    public ProductBase getBaseProduct() {
        return baseProduct;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public String getOriginalName() {
        return originalName;
    }

    public String getMimeType() {
        return mimeType;
    }

    public boolean isPrimary() {
        return primary;
    }

    public int getDisplayOrder() {
        return displayOrder;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
