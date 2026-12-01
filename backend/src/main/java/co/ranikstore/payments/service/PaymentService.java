package co.ranikstore.payments.service;

import co.ranikstore.orders.domain.CustomerOrderStatus;
import co.ranikstore.orders.persistence.CustomerOrder;
import co.ranikstore.orders.persistence.CustomerOrderRepository;
import co.ranikstore.payments.domain.PaymentBalance;
import co.ranikstore.payments.domain.PaymentMethod;
import co.ranikstore.payments.domain.PaymentStatus;
import co.ranikstore.payments.persistence.Payment;
import co.ranikstore.payments.persistence.PaymentOrderTotal;
import co.ranikstore.payments.persistence.PaymentRepository;
import co.ranikstore.payments.service.exception.InvalidPaymentDataException;
import co.ranikstore.payments.service.exception.PaymentNotFoundException;
import co.ranikstore.payments.service.exception.PaymentOrderNotFoundException;
import co.ranikstore.payments.service.exception.PaymentRuleViolationException;
import java.sql.SQLException;
import java.text.Normalizer;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PaymentService {

    private static final int WRITE_RETRIES = 6;

    private final PaymentRepository payments;
    private final CustomerOrderRepository orders;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate writeTransaction;

    public PaymentService(
            PaymentRepository payments,
            CustomerOrderRepository orders,
            JdbcTemplate jdbc,
            PlatformTransactionManager transactionManager) {
        this.payments = payments;
        this.orders = orders;
        this.jdbc = jdbc;
        this.writeTransaction = new TransactionTemplate(transactionManager);
        this.writeTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public String register(String orderId, PaymentData data) {
        String normalizedOrderId = requireUuid(orderId);
        NormalizedPayment normalized = normalize(data);
        return write(() -> {
            lockOrder(normalizedOrderId);
            CustomerOrder order = requireOrder(normalizedOrderId);
            if (order.getStatus() == CustomerOrderStatus.CANCELADO) {
                throw new PaymentRuleViolationException("No se pueden registrar pagos en un pedido cancelado.");
            }
            long totalReceived = payments.sumAmountByOrderIdAndStatus(normalizedOrderId, PaymentStatus.RECEIVED);
            PaymentBalance balance = PaymentBalance.from(order.getTotalCop(), totalReceived);
            if (normalized.amountReceivedCop() > balance.balanceDueCop()) {
                throw new PaymentRuleViolationException("El importe supera el saldo pendiente del pedido.");
            }
            Payment payment = new Payment(
                    order,
                    normalized.method(),
                    normalized.methodLabel(),
                    normalized.amountReceivedCop(),
                    Math.subtractExact(balance.balanceDueCop(), normalized.amountReceivedCop()),
                    Instant.now(),
                    normalized.reference(),
                    normalized.notes());
            return payments.saveAndFlush(payment).getId();
        });
    }

    public PaymentDetail get(String paymentId) {
        Payment payment = payments.findById(requireUuid(paymentId))
                .orElseThrow(() -> new PaymentNotFoundException(paymentId));
        return new PaymentDetail(payment, PaymentBalance.from(
                payment.getOrder().getTotalCop(),
                payments.sumAmountByOrderIdAndStatus(payment.getOrder().getId(), PaymentStatus.RECEIVED)));
    }

    public Page<Payment> listForOrder(String orderId, Pageable pageable) {
        String id = requireUuid(orderId);
        requireOrder(id);
        return payments.findAllByOrder_Id(id, pageable);
    }

    public OrderPaymentSummary summaryForOrder(String orderId, long orderTotalCop) {
        String id = requireUuid(orderId);
        List<Payment> orderPayments = payments.findAllByOrder_IdOrderByReceivedAtDescIdDesc(id);
        long totalReceived = 0;
        for (Payment payment : orderPayments) {
            if (payment.getStatus() == PaymentStatus.RECEIVED) {
                totalReceived = Math.addExact(totalReceived, payment.getAmountReceivedCop());
            }
        }
        return new OrderPaymentSummary(
                PaymentBalance.from(orderTotalCop, totalReceived),
                orderPayments);
    }

    public Map<String, Long> receivedTotalsForOrders(List<String> orderIds) {
        if (orderIds.isEmpty()) return Map.of();
        List<PaymentOrderTotal> totals = payments.sumReceivedByOrderIds(orderIds, PaymentStatus.RECEIVED);
        Map<String, Long> receivedByOrder = new HashMap<>();
        for (PaymentOrderTotal total : totals) {
            receivedByOrder.put(total.getOrderId(), total.getTotalReceivedCop());
        }
        return receivedByOrder;
    }

    public boolean hasReceivedPayments(String orderId) {
        return payments.existsByOrder_IdAndStatus(requireUuid(orderId), PaymentStatus.RECEIVED);
    }

    public String voidPayment(String paymentId, String reason) {
        String id = requireUuid(paymentId);
        String normalizedReason = normalizeRequired(reason, "El motivo de anulación es obligatorio.");
        if (normalizedReason.length() > 1000) {
            throw new InvalidPaymentDataException("El motivo de anulación no puede superar 1000 caracteres.");
        }
        return write(() -> {
            Payment payment = payments.findById(id).orElseThrow(() -> new PaymentNotFoundException(id));
            String orderId = payment.getOrder().getId();
            lockOrder(orderId);
            payment = payments.findById(id).orElseThrow(() -> new PaymentNotFoundException(id));
            if (payment.getStatus() != PaymentStatus.RECEIVED) {
                throw new PaymentRuleViolationException("Solo se puede anular un pago recibido una vez.");
            }
            payment.voidPayment(normalizedReason, Instant.now());
            payments.saveAndFlush(payment);
            return id;
        });
    }

    private CustomerOrder requireOrder(String orderId) {
        return orders.findById(orderId).orElseThrow(() -> new PaymentOrderNotFoundException(orderId));
    }

    private void lockOrder(String orderId) {
        if (jdbc.update(
                "UPDATE customer_order SET updated_at = updated_at WHERE id = ?", orderId) == 0) {
            throw new PaymentOrderNotFoundException(orderId);
        }
    }

    private String write(Supplier<String> action) {
        RuntimeException lastBusy = null;
        for (int attempt = 0; attempt < WRITE_RETRIES; attempt++) {
            try {
                return Objects.requireNonNull(writeTransaction.execute(status -> action.get()));
            } catch (RuntimeException exception) {
                if (!isSqliteBusy(exception)) throw exception;
                lastBusy = exception;
                if (attempt + 1 < WRITE_RETRIES) {
                    try {
                        Thread.sleep(25L << attempt);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Se interrumpió la espera por bloqueo de SQLite.", interrupted);
                    }
                }
            }
        }
        throw Objects.requireNonNull(lastBusy);
    }

    private boolean isSqliteBusy(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException
                    && (sqlException.getErrorCode() == 5 || sqlException.getErrorCode() == 6)) {
                return true;
            }
            if (cause instanceof DataAccessException
                    && cause.getMessage() != null
                    && (cause.getMessage().contains("SQLITE_BUSY")
                            || cause.getMessage().contains("SQLITE_LOCKED"))) {
                return true;
            }
        }
        return false;
    }

    private static NormalizedPayment normalize(PaymentData data) {
        if (data == null) throw new InvalidPaymentDataException("Los datos del pago son obligatorios.");
        PaymentMethod method;
        try {
            method = PaymentMethod.valueOf(data.method());
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new InvalidPaymentDataException("El método de pago no es válido.");
        }
        if (data.amountReceivedCop() == null || data.amountReceivedCop() <= 0) {
            throw new InvalidPaymentDataException("El importe debe ser mayor que cero.");
        }
        String methodLabel = normalizeOptional(data.methodLabel());
        if (method == PaymentMethod.OTHER && methodLabel == null) {
            throw new InvalidPaymentDataException("Indica la etiqueta del otro método de pago.");
        }
        if (methodLabel != null && methodLabel.length() > 120) {
            throw new InvalidPaymentDataException("La etiqueta del método no puede superar 120 caracteres.");
        }
        if (method != PaymentMethod.OTHER && methodLabel != null) {
            throw new InvalidPaymentDataException("La etiqueta personalizada solo se usa con el método Otro.");
        }
        String reference = normalizeOptional(data.reference());
        String notes = normalizeOptional(data.notes());
        if (reference != null && reference.length() > 255) {
            throw new InvalidPaymentDataException("La referencia no puede superar 255 caracteres.");
        }
        if (notes != null && notes.length() > 4000) {
            throw new InvalidPaymentDataException("Las notas no pueden superar 4000 caracteres.");
        }
        return new NormalizedPayment(method, methodLabel, data.amountReceivedCop(), reference, notes);
    }

    private static String normalizeRequired(String value, String message) {
        String normalized = normalizeOptional(value);
        if (normalized == null) throw new InvalidPaymentDataException(message);
        return normalized;
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) return null;
        return Normalizer.normalize(value.strip(), Normalizer.Form.NFKC);
    }

    private static String requireUuid(String value) {
        if (value == null) throw new InvalidPaymentDataException("El identificador UUID es obligatorio.");
        try {
            String canonical = UUID.fromString(value).toString();
            if (!canonical.equals(value)) throw new IllegalArgumentException("UUID no canónico");
            return canonical;
        } catch (IllegalArgumentException exception) {
            throw new InvalidPaymentDataException("El identificador debe ser un UUID canónico de 36 caracteres.");
        }
    }

    public record PaymentData(
            String method,
            String methodLabel,
            Long amountReceivedCop,
            String reference,
            String notes) {
    }

    public record PaymentDetail(Payment payment, PaymentBalance balance) {
    }

    public record OrderPaymentSummary(PaymentBalance balance, List<Payment> payments) {
    }

    private record NormalizedPayment(
            PaymentMethod method,
            String methodLabel,
            Long amountReceivedCop,
            String reference,
            String notes) {
    }
}
