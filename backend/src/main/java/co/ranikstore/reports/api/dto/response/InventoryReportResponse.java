package co.ranikstore.reports.api.dto.response;

import co.ranikstore.catalog.api.dto.response.PageResponse;

public record InventoryReportResponse(
        long variantCount,
        long lowStockVariantCount,
        long outOfStockVariantCount,
        PageResponse<InventoryStockRow> variants) {
}
