export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export interface ReportBreakdown {
  key: string;
  count: number;
  amountCop: string;
}

export interface DashboardOrderActivity {
  id: string;
  orderNumber: string;
  buyerNameSnapshot: string;
  status: string;
  placedAt: string;
  totalCop: string;
}

export interface StockAlert {
  variantId: string;
  productName: string;
  sku: string;
  quantityOnHand: number;
  quantityReserved: number;
  quantityAvailable: number;
  minimumStock: number;
  stockStatus: string;
}

export interface DashboardResponse {
  from: string;
  to: string;
  orderCount: number;
  salesTotalCop: string;
  receivedTotalCop: string;
  receivableTotalCop: string;
  pendingOrderCount: number;
  inProgressOrderCount: number;
  lowStockVariantCount: number;
  outOfStockVariantCount: number;
  openOrders: DashboardOrderActivity[];
  stockAlerts: StockAlert[];
}

export interface SalesOrderRow {
  id: string;
  orderNumber: string;
  placedAt: string;
  buyerNameSnapshot: string;
  status: string;
  channel: string;
  totalCop: string;
}

export interface SalesReportResponse {
  from: string;
  to: string;
  salesTotalCop: string;
  orderCount: number;
  statusBreakdown: ReportBreakdown[];
  channelBreakdown: ReportBreakdown[];
  orders: Page<SalesOrderRow>;
}

export interface PaymentMethodBreakdown {
  method: string;
  methodLabel: string | null;
  paymentCount: number;
  amountCop: string;
}

export interface ReceiptRow {
  id: string;
  orderNumber: string;
  buyerNameSnapshot: string;
  receivedAt: string;
  method: string;
  methodLabel: string | null;
  amountReceivedCop: string;
  reference: string | null;
}

export interface ReceiptsReportResponse {
  from: string;
  to: string;
  receivedTotalCop: string;
  paymentCount: number;
  methodBreakdown: PaymentMethodBreakdown[];
  payments: Page<ReceiptRow>;
}

export interface ReceivableRow {
  id: string;
  orderNumber: string;
  customerId: string | null;
  buyerNameSnapshot: string;
  buyerPhoneSnapshot: string | null;
  placedAt: string;
  status: string;
  totalCop: string;
  totalReceivedCop: string;
  balanceDueCop: string;
}

export interface ReceivablesReportResponse {
  from: string;
  to: string;
  totalBalanceDueCop: string;
  orderCount: number;
  orders: Page<ReceivableRow>;
}

export interface InventoryStockRow {
  variantId: string;
  productName: string;
  sku: string;
  quantityOnHand: number;
  quantityReserved: number;
  quantityAvailable: number;
  minimumStock: number;
  stockStatus: string;
}

export interface InventoryReportResponse {
  variantCount: number;
  lowStockVariantCount: number;
  outOfStockVariantCount: number;
  variants: Page<InventoryStockRow>;
}

export type ReportKind = 'sales' | 'receipts' | 'receivables' | 'inventory';
