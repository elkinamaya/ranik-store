package co.ranikstore.payments.persistence;

import co.ranikstore.payments.domain.PaymentStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, String> {

    @EntityGraph(attributePaths = "order")
    List<Payment> findAllByOrder_IdOrderByReceivedAtDescIdDesc(String orderId);

    @EntityGraph(attributePaths = "order")
    Page<Payment> findAllByOrder_Id(String orderId, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = "order")
    Optional<Payment> findById(String id);

    boolean existsByOrder_IdAndStatus(String orderId, PaymentStatus status);

    @Query("""
            select coalesce(sum(payment.amountReceivedCop), 0)
            from Payment payment
            where payment.order.id = :orderId and payment.status = :status
            """)
    Long sumAmountByOrderIdAndStatus(
            @Param("orderId") String orderId, @Param("status") PaymentStatus status);

    @Query("""
            select payment.order.id as orderId, sum(payment.amountReceivedCop) as totalReceivedCop
            from Payment payment
            where payment.order.id in :orderIds and payment.status = :status
            group by payment.order.id
            """)
    List<PaymentOrderTotal> sumReceivedByOrderIds(
            @Param("orderIds") List<String> orderIds, @Param("status") PaymentStatus status);
}
