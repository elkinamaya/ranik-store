package co.ranikstore.reports.api.dto.response;

import co.ranikstore.catalog.api.dto.response.PageResponse;
import java.time.LocalDate;

public record ReceivablesReportResponse(
        LocalDate from,
        LocalDate to,
        String totalBalanceDueCop,
        long orderCount,
        PageResponse<ReceivableRow> orders) {
}
