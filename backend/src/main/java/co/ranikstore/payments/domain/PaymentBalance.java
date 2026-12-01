package co.ranikstore.payments.domain;

public record PaymentBalance(long totalReceivedCop, long balanceDueCop, OrderPaymentStatus status) {

    public static PaymentBalance from(long orderTotalCop, long totalReceivedCop) {
        if (orderTotalCop < 0 || totalReceivedCop < 0 || totalReceivedCop > orderTotalCop) {
            throw new IllegalStateException("El recaudo del pedido no tiene un valor consistente.");
        }
        long balanceDue = orderTotalCop - totalReceivedCop;
        OrderPaymentStatus status = orderTotalCop == 0 || balanceDue == 0
                ? OrderPaymentStatus.PAGADO
                : totalReceivedCop == 0 ? OrderPaymentStatus.SIN_PAGO : OrderPaymentStatus.PARCIAL;
        return new PaymentBalance(totalReceivedCop, balanceDue, status);
    }
}
