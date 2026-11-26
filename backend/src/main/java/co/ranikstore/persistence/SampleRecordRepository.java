package co.ranikstore.persistence;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SampleRecordRepository extends JpaRepository<SampleRecord, String> {

    Optional<SampleRecord> findByLabel(String label);
}
