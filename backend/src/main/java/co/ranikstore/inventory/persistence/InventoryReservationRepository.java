package co.ranikstore.inventory.persistence;

import co.ranikstore.orders.domain.ReservationStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryReservationRepository extends JpaRepository<InventoryReservation, String> {

    @Query("""
            select coalesce(sum(reservation.quantity), 0)
            from InventoryReservation reservation
            where reservation.variant.id = :variantId and reservation.status = :status
            """)
    Long sumQuantityByVariantAndStatus(
            @Param("variantId") String variantId, @Param("status") ReservationStatus status);

    List<InventoryReservation> findAllByOrderItem_Order_Id(String orderId);

    Optional<InventoryReservation> findByOrderItem_Id(String orderItemId);
}
