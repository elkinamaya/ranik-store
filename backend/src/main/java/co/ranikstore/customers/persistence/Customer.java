package co.ranikstore.customers.persistence;

import co.ranikstore.catalog.persistence.InstantEpochMillisConverter;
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
@Table(name = "customer")
public class Customer {

    @Id
    @Column(nullable = false, length = 36)
    private String id;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(name = "phone_normalized", nullable = false, length = 30)
    private String phoneNormalized;

    @Column(name = "phone_display", nullable = false, length = 40)
    private String phoneDisplay;

    @Column(length = 254)
    private String email;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(length = 1000)
    private String address;

    @Column(length = 160)
    private String city;

    @Column(length = 160)
    private String neighborhood;

    @Column(nullable = false)
    private boolean active = true;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "INTEGER")
    private Instant createdAt;

    @Convert(converter = InstantEpochMillisConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "INTEGER")
    private Instant updatedAt;

    protected Customer() {
    }

    public Customer(String name, String phoneNormalized, String phoneDisplay, String email, String notes) {
        this.name = name;
        this.phoneNormalized = phoneNormalized;
        this.phoneDisplay = phoneDisplay;
        this.email = email;
        this.notes = notes;
    }

    public Customer(
            String name,
            String phoneNormalized,
            String phoneDisplay,
            String email,
            String notes,
            String address,
            String city,
            String neighborhood) {
        this(name, phoneNormalized, phoneDisplay, email, notes);
        this.address = address;
        this.city = city;
        this.neighborhood = neighborhood;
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

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPhoneNormalized() {
        return phoneNormalized;
    }

    public void setPhoneNormalized(String phoneNormalized) {
        this.phoneNormalized = phoneNormalized;
    }

    public String getPhoneDisplay() {
        return phoneDisplay;
    }

    public void setPhoneDisplay(String phoneDisplay) {
        this.phoneDisplay = phoneDisplay;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getNeighborhood() {
        return neighborhood;
    }

    public void setNeighborhood(String neighborhood) {
        this.neighborhood = neighborhood;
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
