package co.ranikstore.storeconfig.persistence;

import co.ranikstore.catalog.persistence.InstantEpochMillisConverter;
import co.ranikstore.storeconfig.domain.StoreDateFormat;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "store_profile")
public class StoreProfile {

    @Id
    @Column(nullable = false, length = 36)
    private String id;

    @Column(name = "singleton_key", nullable = false, unique = true)
    private int singletonKey = 1;

    @Column(name = "commercial_name", nullable = false, length = 160)
    private String commercialName;

    @Column(name = "logo_relative_path", length = 100)
    private String logoRelativePath;

    @Column(length = 40)
    private String phone;

    @Column(length = 40)
    private String whatsapp;

    @Column(length = 255)
    private String address;

    @Column(length = 100)
    private String city;

    @Column(length = 100)
    private String department;

    @Column(name = "receipt_details", columnDefinition = "TEXT")
    private String receiptDetails;

    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode = "COP";

    @Column(nullable = false, length = 64)
    private String timezone = "America/Bogota";

    @Convert(converter = StoreDateFormatConverter.class)
    @Column(name = "date_format", nullable = false, length = 16)
    private StoreDateFormat dateFormat = StoreDateFormat.DD_MM_YYYY;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "INTEGER")
    private Instant updatedAt;

    protected StoreProfile() {
    }

    public StoreProfile(String commercialName) {
        this.commercialName = commercialName;
    }

    @PrePersist
    void beforeInsert() {
        if (id == null) id = UUID.randomUUID().toString();
        updatedAt = Instant.now();
    }

    @PreUpdate
    void beforeUpdate() {
        updatedAt = Instant.now();
    }

    public void update(
            String commercialName,
            String phone,
            String whatsapp,
            String address,
            String city,
            String department,
            String receiptDetails,
            StoreDateFormat dateFormat) {
        this.commercialName = commercialName;
        this.phone = phone;
        this.whatsapp = whatsapp;
        this.address = address;
        this.city = city;
        this.department = department;
        this.receiptDetails = receiptDetails;
        this.dateFormat = dateFormat;
    }

    public String getId() { return id; }
    public int getSingletonKey() { return singletonKey; }
    public String getCommercialName() { return commercialName; }
    public String getLogoRelativePath() { return logoRelativePath; }
    public void setLogoRelativePath(String logoRelativePath) { this.logoRelativePath = logoRelativePath; }
    public String getPhone() { return phone; }
    public String getWhatsapp() { return whatsapp; }
    public String getAddress() { return address; }
    public String getCity() { return city; }
    public String getDepartment() { return department; }
    public String getReceiptDetails() { return receiptDetails; }
    public String getCurrencyCode() { return currencyCode; }
    public String getTimezone() { return timezone; }
    public StoreDateFormat getDateFormat() { return dateFormat; }
    public Instant getUpdatedAt() { return updatedAt; }
}
