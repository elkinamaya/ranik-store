package co.ranikstore.orders.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderStatusHistoryRepository extends JpaRepository<OrderStatusHistory, String> {

    List<OrderStatusHistory> findAllByOrder_IdOrderByOccurredAtAsc(String orderId);
}
