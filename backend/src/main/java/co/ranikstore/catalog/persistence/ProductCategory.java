package co.ranikstore.catalog.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.text.Normalizer;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Entity
@Table(name = "product_category")
public class ProductCategory {

    @Id
    @Column(nullable = false, length = 36)
    private String id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "name_key", nullable = false, length = 100, unique = true)
    private String nameKey;

    @Column(length = 500)
    private String description;

    @Column(nullable = false)
    private boolean active = true;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "INTEGER")
    private Instant createdAt;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "INTEGER")
    private Instant updatedAt;

    protected ProductCategory() {
    }

    public ProductCategory(String name, String description) {
        this.name = name;
        this.description = description;
    }

    public ProductCategory(String name) {
        this(name, null);
    }

    @PrePersist
    void beforeInsert() {
        if (id == null) id = UUID.randomUUID().toString();
        nameKey = normalizedNameKey(name);
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void beforeUpdate() {
        nameKey = normalizedNameKey(name);
        updatedAt = Instant.now();
    }

    public static String normalizedNameKey(String name) {
        if (name == null) return null;
        String compatibilityNormalized = Normalizer.normalize(name, Normalizer.Form.NFKC).strip();
        return compatibilityNormalized.replaceAll("(?U)\\s+", " ").toLowerCase(Locale.ROOT);
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getNameKey() {
        return nameKey;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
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
