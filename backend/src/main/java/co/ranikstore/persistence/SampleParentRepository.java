package co.ranikstore.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SampleParentRepository extends JpaRepository<SampleParent, String> {
}
