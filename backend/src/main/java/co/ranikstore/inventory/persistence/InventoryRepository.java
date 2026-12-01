package co.ranikstore.inventory.persistence;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface InventoryRepository extends JpaRepository<Inventory, String>, JpaSpecificationExecutor<Inventory> {

    @EntityGraph(attributePaths = {"variant", "variant.baseProduct"})
    Optional<Inventory> findByVariant_Id(String variantId);

    boolean existsByVariant_Id(String variantId);

    @Override
    @EntityGraph(attributePaths = {"variant", "variant.baseProduct"})
    Page<Inventory> findAll(Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"variant", "variant.baseProduct"})
    Page<Inventory> findAll(
            org.springframework.data.jpa.domain.Specification<Inventory> specification, Pageable pageable);
}
