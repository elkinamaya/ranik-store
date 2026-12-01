import { apiRequest } from '../../api/client';
import type {
  DashboardResponse,
  InventoryReportResponse,
  Page,
  ReceivablesReportResponse,
  ReceiptsReportResponse,
  SalesReportResponse,
} from './reportTypes';

const PAGE_SIZE = 100;

function query(from: string, to: string, page: number, size: number): string {
  return `from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}&page=${page}&size=${size}`;
}

async function collectPages<T, TResponse>(
  load: (page: number, size: number) => Promise<TResponse>,
  getPage: (response: TResponse) => Page<T>,
): Promise<{ firstResponse: TResponse; rows: T[] }> {
  const firstResponse = await load(0, PAGE_SIZE);
  const firstPage = getPage(firstResponse);
  const rows = [...firstPage.content];
  for (let page = 1; page < firstPage.totalPages; page += 1) {
    const response = await load(page, PAGE_SIZE);
    rows.push(...getPage(response).content);
  }
  return { firstResponse, rows };
}

export const reportService = {
  dashboard(from: string, to: string) {
    return apiRequest<DashboardResponse>(`/api/dashboard?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`);
  },
  sales(from: string, to: string, page = 0, size = 20) {
    return apiRequest<SalesReportResponse>(`/api/reports/sales?${query(from, to, page, size)}`);
  },
  receipts(from: string, to: string, page = 0, size = 20) {
    return apiRequest<ReceiptsReportResponse>(`/api/reports/receipts?${query(from, to, page, size)}`);
  },
  receivables(from: string, to: string, page = 0, size = 20) {
    return apiRequest<ReceivablesReportResponse>(`/api/reports/receivables?${query(from, to, page, size)}`);
  },
  inventory(page = 0, size = 20) {
    return apiRequest<InventoryReportResponse>(`/api/reports/inventory?page=${page}&size=${size}`);
  },
  async exportSales(from: string, to: string) {
    return collectPages(
      (page, size) => reportService.sales(from, to, page, size),
      (response) => response.orders,
    );
  },
  async exportReceipts(from: string, to: string) {
    return collectPages(
      (page, size) => reportService.receipts(from, to, page, size),
      (response) => response.payments,
    );
  },
  async exportReceivables(from: string, to: string) {
    return collectPages(
      (page, size) => reportService.receivables(from, to, page, size),
      (response) => response.orders,
    );
  },
  async exportInventory() {
    return collectPages(
      (page, size) => reportService.inventory(page, size),
      (response) => response.variants,
    );
  },
};
