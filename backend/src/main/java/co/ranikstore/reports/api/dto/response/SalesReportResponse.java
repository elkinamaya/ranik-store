package co.ranikstore.reports.api.dto.response;

import co.ranikstore.catalog.api.dto.response.PageResponse;
import java.time.LocalDate;
import java.util.List;

public record SalesReportResponse(
        LocalDate from,
        LocalDate to,
        String salesTotalCop,
        long orderCount,
        List<ReportBreakdown> statusBreakdown,
        List<ReportBreakdown> channelBreakdown,
        PageResponse<SalesOrderRow> orders) {
}
