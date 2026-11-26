package co.ranikstore.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "sample_record")
public class SampleRecord {

    @Id
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "parent_id", nullable = false)
    private SampleParent parent;

    @Column(nullable = false, length = 200)
    private String label;

    @Column(nullable = false)
    private long quantity;

    protected SampleRecord() {
    }

    public SampleRecord(SampleParent parent, String label, long quantity) {
        this.id = UUID.randomUUID().toString();
        this.parent = parent;
        this.label = label;
        this.quantity = quantity;
    }

    public String getId() {
        return id;
    }

    public SampleParent getParent() {
        return parent;
    }

    public String getLabel() {
        return label;
    }

    public long getQuantity() {
        return quantity;
    }
}
