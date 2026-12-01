package co.ranikstore.reports.api.dto.response;

import java.time.LocalDate;
import java.util.List;

public record DashboardResponse(
        LocalDate from,
        LocalDate to,
        long orderCount,
        String salesTotalCop,
        String receivedTotalCop,
        String receivableTotalCop,
        long pendingOrderCount,
        long inProgressOrderCount,
        long lowStockVariantCount,
        long outOfStockVariantCount,
        List<DashboardOrderActivity> openOrders,
        List<StockAlert> stockAlerts) {
}
