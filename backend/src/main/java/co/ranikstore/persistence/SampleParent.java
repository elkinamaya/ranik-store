package co.ranikstore.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "sample_parent")
public class SampleParent {

    @Id
    private String id;

    @Column(nullable = false, unique = true, length = 200)
    private String name;

    protected SampleParent() {
    }

    public SampleParent(String name) {
        this.id = UUID.randomUUID().toString();
        this.name = name;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }
}
