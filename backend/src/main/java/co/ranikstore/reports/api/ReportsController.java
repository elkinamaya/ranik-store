package co.ranikstore.reports.api;

import co.ranikstore.reports.api.dto.response.DashboardResponse;
import co.ranikstore.reports.api.dto.response.InventoryReportResponse;
import co.ranikstore.reports.api.dto.response.ReceivablesReportResponse;
import co.ranikstore.reports.api.dto.response.ReceiptsReportResponse;
import co.ranikstore.reports.api.dto.response.SalesReportResponse;
import co.ranikstore.reports.domain.ReportDateRange;
import co.ranikstore.reports.service.ReportService;
import java.time.LocalDate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ReportsController {

    private final ReportService reports;

    public ReportsController(ReportService reports) {
        this.reports = reports;
    }

    @GetMapping("/dashboard")
    public DashboardResponse dashboard(
            @RequestParam LocalDate from,
            @RequestParam LocalDate to) {
        return reports.dashboard(ReportDateRange.of(from, to));
    }

    @GetMapping("/reports/sales")
    public SalesReportResponse sales(
            @RequestParam LocalDate from,
            @RequestParam LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        ReportPageRequest.validate(page, size);
        return reports.sales(ReportDateRange.of(from, to), page, size);
    }

    @GetMapping("/reports/receipts")
    public ReceiptsReportResponse receipts(
            @RequestParam LocalDate from,
            @RequestParam LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        ReportPageRequest.validate(page, size);
        return reports.receipts(ReportDateRange.of(from, to), page, size);
    }

    @GetMapping("/reports/receivables")
    public ReceivablesReportResponse receivables(
            @RequestParam LocalDate from,
            @RequestParam LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        ReportPageRequest.validate(page, size);
        return reports.receivables(ReportDateRange.of(from, to), page, size);
    }

    @GetMapping("/reports/inventory")
    public InventoryReportResponse inventory(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        ReportPageRequest.validate(page, size);
        return reports.inventory(page, size);
    }
}
