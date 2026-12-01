package co.ranikstore.orders.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderItemRepository extends JpaRepository<OrderItem, String> {

    List<OrderItem> findAllByOrder_IdOrderByLineNumberAsc(String orderId);

    void deleteAllByOrder_Id(String orderId);
}
