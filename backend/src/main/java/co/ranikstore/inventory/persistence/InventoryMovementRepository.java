package co.ranikstore.inventory.persistence;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InventoryMovementRepository extends JpaRepository<InventoryMovement, String> {

    List<InventoryMovement> findAllByVariant_IdOrderByOccurredAtDesc(String variantId);

    Page<InventoryMovement> findAllByVariant_Id(String variantId, Pageable pageable);
}
