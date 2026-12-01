package co.ranikstore.reports.api.dto.response;

public record PaymentMethodBreakdown(String method, String methodLabel, long paymentCount, String amountCop) {
}
