package co.ranikstore.reports.api.dto.response;

import co.ranikstore.catalog.api.dto.response.PageResponse;
import java.time.LocalDate;
import java.util.List;

public record ReceiptsReportResponse(
        LocalDate from,
        LocalDate to,
        String receivedTotalCop,
        long paymentCount,
        List<PaymentMethodBreakdown> methodBreakdown,
        PageResponse<ReceiptRow> payments) {
}
