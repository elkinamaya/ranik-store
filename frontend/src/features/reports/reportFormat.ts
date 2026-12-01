import type {
  InventoryStockRow,
  ReceivableRow,
  ReceiptRow,
  SalesOrderRow,
} from './reportTypes';

const currencyFormatter = new Intl.NumberFormat('es-CO', {
  style: 'currency',
  currency: 'COP',
  maximumFractionDigits: 0,
});
const integerFormatter = new Intl.NumberFormat('es-CO', { maximumFractionDigits: 0 });
const dateFormatter = new Intl.DateTimeFormat('es-CO', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: 'America/Bogota',
});

const statusLabels: Record<string, string> = {
  RECIBIDO: 'Recibido',
  CONFIRMADO: 'Confirmado',
  EN_PREPARACION: 'En preparación',
  LISTO_PARA_ENVIO: 'Listo para envío',
  ENVIADO: 'Enviado',
  ENTREGADO: 'Entregado',
  LISTO_PARA_RECOGIDA: 'Listo para recoger',
  CANCELADO: 'Cancelado',
};

const methodLabels: Record<string, string> = {
  CASH: 'Efectivo',
  TRANSFER: 'Transferencia',
  NEQUI: 'Nequi',
  OTHER: 'Otro',
};

export function formatCop(value: string): string {
  return currencyFormatter.format(BigInt(value));
}

export function formatInteger(value: number): string {
  return integerFormatter.format(value);
}

export function formatReportDate(value: string): string {
  return dateFormatter.format(new Date(value));
}

export function labelStatus(value: string): string {
  return statusLabels[value] ?? value;
}

export function labelMethod(value: string, customLabel?: string | null): string {
  return value === 'OTHER' ? customLabel || 'Otro' : methodLabels[value] ?? value;
}

function csvCell(value: string | number): string {
  const text = String(value);
  const safe = /^[\s]*[=+\-@]/.test(text) ? `'${text}` : text;
  return `"${safe.replaceAll('"', '""')}"`;
}

export function createCsv(rows: Array<Array<string | number>>): string {
  return `\uFEFF${rows.map((row) => row.map(csvCell).join(';')).join('\r\n')}\r\n`;
}

export function salesCsv(
  from: string,
  to: string,
  total: string,
  count: number,
  statusRows: Array<{ key: string; count: number; amountCop: string }>,
  channelRows: Array<{ key: string; count: number; amountCop: string }>,
  orders: SalesOrderRow[],
): string {
  return createCsv([
    ['Reporte de ventas'],
    ['Periodo', `${from} a ${to}`],
    ['Total vendido', formatCop(total)],
    ['Cantidad de pedidos', count],
    [],
    ['Desglose por estado'],
    ['Estado', 'Pedidos', 'Total vendido'],
    ...statusRows.map((row) => [labelStatus(row.key), row.count, formatCop(row.amountCop)]),
    [],
    ['Desglose por canal'],
    ['Canal', 'Pedidos', 'Total vendido'],
    ...channelRows.map((row) => [row.key === 'WHATSAPP' ? 'WhatsApp' : 'Presencial', row.count, formatCop(row.amountCop)]),
    [],
    ['Pedidos'],
    ['Número', 'Fecha', 'Cliente', 'Estado', 'Canal', 'Total'],
    ...orders.map((order) => [
      order.orderNumber,
      formatReportDate(order.placedAt),
      order.buyerNameSnapshot,
      labelStatus(order.status),
      order.channel === 'WHATSAPP' ? 'WhatsApp' : 'Presencial',
      formatCop(order.totalCop),
    ]),
  ]);
}

export function receiptsCsv(
  from: string,
  to: string,
  total: string,
  count: number,
  methods: Array<{ method: string; methodLabel: string | null; paymentCount: number; amountCop: string }>,
  payments: ReceiptRow[],
): string {
  return createCsv([
    ['Reporte de recaudos'],
    ['Periodo', `${from} a ${to}`],
    ['Dinero recibido', formatCop(total)],
    ['Cantidad de pagos recibidos', count],
    [],
    ['Desglose por método de pago'],
    ['Método', 'Pagos', 'Dinero recibido'],
    ...methods.map((method) => [
      labelMethod(method.method, method.methodLabel),
      method.paymentCount,
      formatCop(method.amountCop),
    ]),
    [],
    ['Pagos'],
    ['Pedido', 'Cliente', 'Fecha de recepción', 'Método', 'Importe recibido', 'Referencia'],
    ...payments.map((payment) => [
      payment.orderNumber,
      payment.buyerNameSnapshot,
      formatReportDate(payment.receivedAt),
      labelMethod(payment.method, payment.methodLabel),
      formatCop(payment.amountReceivedCop),
      payment.reference ?? '',
    ]),
  ]);
}

export function receivablesCsv(
  from: string,
  to: string,
  total: string,
  rows: ReceivableRow[],
): string {
  return createCsv([
    ['Reporte de cuentas por cobrar'],
    ['Periodo de creación de pedidos', `${from} a ${to}`],
    ['Saldo pendiente total', formatCop(total)],
    [],
    ['Pedido', 'Cliente', 'Teléfono', 'Fecha', 'Estado', 'Total del pedido', 'Recibido', 'Saldo pendiente'],
    ...rows.map((order) => [
      order.orderNumber,
      order.buyerNameSnapshot,
      order.buyerPhoneSnapshot ?? '',
      formatReportDate(order.placedAt),
      labelStatus(order.status),
      formatCop(order.totalCop),
      formatCop(order.totalReceivedCop),
      formatCop(order.balanceDueCop),
    ]),
  ]);
}

export function inventoryCsv(rows: InventoryStockRow[]): string {
  return createCsv([
    ['Reporte de inventario actual'],
    ['Las existencias son una fotografía actual y no tienen filtro histórico.'],
    [],
    ['Producto', 'SKU', 'Existencias físicas', 'Reservadas', 'Disponibles', 'Stock mínimo', 'Estado'],
    ...rows.map((item) => [
      item.productName,
      item.sku,
      item.quantityOnHand,
      item.quantityReserved,
      item.quantityAvailable,
      item.minimumStock,
      item.stockStatus === 'SIN_EXISTENCIAS'
        ? 'Sin existencias'
        : item.stockStatus === 'BAJO' ? 'Bajo' : 'Suficiente',
    ]),
  ]);
}
