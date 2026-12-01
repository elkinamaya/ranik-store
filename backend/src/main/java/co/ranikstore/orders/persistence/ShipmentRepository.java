package co.ranikstore.orders.persistence;

import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShipmentRepository extends JpaRepository<Shipment, String> {

    @EntityGraph(attributePaths = "order")
    Optional<Shipment> findByOrder_Id(String orderId);
}
