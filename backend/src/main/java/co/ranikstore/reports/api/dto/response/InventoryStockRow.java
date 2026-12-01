package co.ranikstore.reports.api.dto.response;

public record InventoryStockRow(
        String variantId,
        String productName,
        String sku,
        int quantityOnHand,
        int quantityReserved,
        int quantityAvailable,
        int minimumStock,
        String stockStatus) {
}
