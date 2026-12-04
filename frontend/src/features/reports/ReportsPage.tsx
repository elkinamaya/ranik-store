import { Component, useEffect, useRef, useState, type ErrorInfo } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { ApiError } from '../../api/ApiError';
import { Badge } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { Card } from '../../components/ui/Card';
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/Feedback';
import { Select } from '../../components/ui/Select';
import { Toast } from '../../components/ui/Toast';
import { ReportPeriodControls } from './ReportPeriodControls';
import {
  formatCop,
  formatInteger,
  formatReportDate,
  inventoryCsv,
  labelMethod,
  labelStatus,
  receivablesCsv,
  receiptsCsv,
  salesCsv,
} from './reportFormat';
import { isValidReportPeriod, resolveReportPeriod, type ReportPeriod } from './reportPeriods';
import { reportService } from './reportService';
import type {
  InventoryReportResponse,
  Page,
  ReceivablesReportResponse,
  ReceiptsReportResponse,
  ReportKind,
  SalesReportResponse,
} from './reportTypes';
import './reports.css';

type ReportResponse =
  | SalesReportResponse
  | ReceiptsReportResponse
  | ReceivablesReportResponse
  | InventoryReportResponse;

type ReportData =
  | { kind: 'sales'; response: SalesReportResponse }
  | { kind: 'receipts'; response: ReceiptsReportResponse }
  | { kind: 'receivables'; response: ReceivablesReportResponse }
  | { kind: 'inventory'; response: InventoryReportResponse };

const reportOptions = [
  { value: 'sales', label: 'Ventas' },
  { value: 'receipts', label: 'Recaudo' },
  { value: 'receivables', label: 'Cuentas por cobrar' },
  { value: 'inventory', label: 'Inventario' },
];
const PAGE_SIZE = 20;

function isReportKind(value: string | null): value is ReportKind {
  return value === 'sales' || value === 'receipts' || value === 'receivables' || value === 'inventory';
}

function readableError(error: unknown): string {
  return error instanceof ApiError ? error.message : 'No fue posible consultar el reporte.';
}

function reportPage(data: ReportResponse | undefined, kind: ReportKind): Pick<Page<unknown>, 'totalElements' | 'totalPages' | 'last'> | undefined {
  if (!data) return undefined;
  const page = kind === 'sales'
    ? (data as SalesReportResponse).orders
    : kind === 'receipts'
      ? (data as ReceiptsReportResponse).payments
      : kind === 'receivables'
        ? (data as ReceivablesReportResponse).orders
        : (data as InventoryReportResponse).variants;
  return { totalElements: page.totalElements, totalPages: page.totalPages, last: page.last };
}

export function ReportsPage() {
  return <ReportsErrorBoundary />;
}

class ReportsErrorBoundary extends Component<{}, { hasError: boolean; retryKey: number }> {
  state = { hasError: false, retryKey: 0 };

  static getDerivedStateFromError() {
    return { hasError: true };
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error('No fue posible mostrar el reporte.', error, info.componentStack);
  }

  retry = () => this.setState(({ retryKey }) => ({
    hasError: false,
    retryKey: retryKey + 1,
  }));

  render() {
    if (this.state.hasError) {
      return (
        <div className="reports-page">
          <ErrorState
            title="No se pudo mostrar el reporte"
            description="Ocurrió un problema al presentar los datos. La información no fue modificada."
          >
            <Button type="button" variant="secondary" onClick={this.retry}>Volver a cargar</Button>
          </ErrorState>
        </div>
      );
    }
    return <ReportsContent key={this.state.retryKey} />;
  }
}

function ReportsContent() {
  const [searchParams, setSearchParams] = useSearchParams();
  const [kind, setKind] = useState<ReportKind>(() => {
    const requested = searchParams.get('type');
    return isReportKind(requested) ? requested : 'sales';
  });
  const [period, setPeriod] = useState<ReportPeriod>(() => resolveReportPeriod('today'));
  const [page, setPage] = useState(0);
  const [data, setData] = useState<ReportData>();
  const [loading, setLoading] = useState(true);
  const [exporting, setExporting] = useState(false);
  const [error, setError] = useState<string>();
  const [toast, setToast] = useState<string>();
  const [reloadKey, setReloadKey] = useState(0);
  const requestId = useRef(0);

  useEffect(() => {
    const requested = searchParams.get('type');
    if (isReportKind(requested) && requested !== kind) {
      setKind(requested);
      setPage(0);
    }
  }, [kind, searchParams]);

  useEffect(() => {
    const request = ++requestId.current;
    if (kind !== 'inventory' && !isValidReportPeriod(period)) {
      setData(undefined);
      setLoading(false);
      setError(undefined);
      return () => { requestId.current += 1; };
    }
    setLoading(true);
    setError(undefined);
    setData(undefined);
    const load: Promise<ReportData> = kind === 'sales'
      ? reportService.sales(period.from, period.to, page, PAGE_SIZE)
        .then((response) => ({ kind, response }))
      : kind === 'receipts'
        ? reportService.receipts(period.from, period.to, page, PAGE_SIZE)
          .then((response) => ({ kind, response }))
        : kind === 'receivables'
          ? reportService.receivables(period.from, period.to, page, PAGE_SIZE)
            .then((response) => ({ kind, response }))
          : reportService.inventory(page, PAGE_SIZE)
            .then((response) => ({ kind, response }));
    void load
      .then((report) => {
        if (request === requestId.current) setData(report);
      })
      .catch((cause: unknown) => {
        if (request === requestId.current) setError(readableError(cause));
      })
      .finally(() => {
        if (request === requestId.current) setLoading(false);
      });
    return () => { requestId.current += 1; };
  }, [kind, page, period, reloadKey]);

  function changeKind(value: string) {
    if (!isReportKind(value)) return;
    setKind(value);
    setPage(0);
    setSearchParams({ type: value }, { replace: true });
  }

  async function exportReport() {
    if (kind !== 'inventory' && !isValidReportPeriod(period)) return;
    setExporting(true);
    setError(undefined);
    try {
      const currentDate = resolveReportPeriod('today').from;
      let filename: string;
      let csv: string;
      if (kind === 'sales') {
        const result = await reportService.exportSales(period.from, period.to);
        const report = result.firstResponse;
        filename = `ranik-sales-${period.from}-${period.to}.csv`;
        csv = salesCsv(period.from, period.to, report.salesTotalCop, report.orderCount,
          report.statusBreakdown, report.channelBreakdown, result.rows);
      } else if (kind === 'receipts') {
        const result = await reportService.exportReceipts(period.from, period.to);
        const report = result.firstResponse;
        filename = `ranik-receipts-${period.from}-${period.to}.csv`;
        csv = receiptsCsv(period.from, period.to, report.receivedTotalCop, report.paymentCount,
          report.methodBreakdown, result.rows);
      } else if (kind === 'receivables') {
        const result = await reportService.exportReceivables(period.from, period.to);
        const report = result.firstResponse;
        filename = `ranik-receivables-${period.from}-${period.to}.csv`;
        csv = receivablesCsv(period.from, period.to, report.totalBalanceDueCop, result.rows);
      } else {
        const result = await reportService.exportInventory();
        filename = `ranik-inventory-${currentDate}.csv`;
        csv = inventoryCsv(result.rows);
      }
      const result = await window.ranik.exportReportCsv(filename, csv);
      if (result.saved) setToast('El reporte CSV se guardó correctamente.');
    } catch (cause) {
      setError(readableError(cause));
    } finally {
      setExporting(false);
    }
  }

  const currentData = data?.kind === kind ? data.response : undefined;
  const currentPage = reportPage(currentData, kind);
  const hasDateError = kind !== 'inventory' && !isValidReportPeriod(period);

  return (
    <div className="reports-page">
      <div className="reports-toolbar">
        <Select label="Tipo de reporte" name="report-kind" options={reportOptions} value={kind}
          onChange={(event) => changeKind(event.target.value)} />
        {kind !== 'inventory' && <ReportPeriodControls period={period} onChange={(next) => {
          setPeriod(next);
          setPage(0);
        }} />}
        <Button type="button" variant="secondary" onClick={() => void exportReport()}
          disabled={loading || exporting || hasDateError}>
          {exporting ? 'Preparando CSV…' : 'Exportar CSV'}
        </Button>
      </div>
      {kind === 'inventory' && (
        <p className="report-note report-period-note">
          Este informe muestra la fotografía actual de existencias; el inventario no conserva historial por fechas.
        </p>
      )}
      {hasDateError && <ErrorState title="Rango de fechas no válido"
        description="La fecha inicial no puede ser posterior a la fecha final." />}
      {error && (
        <ErrorState title={error}>
          <Button type="button" variant="secondary" onClick={() => setReloadKey((key) => key + 1)}>
            Reintentar
          </Button>
        </ErrorState>
      )}
      {loading && <LoadingState title="Cargando reporte" description="Consultando los datos filtrados en el servicio local." />}
      {!loading && !error && currentData && <Summary data={currentData} kind={kind} />}
      <Card className="report-card report-table-card">
        {!loading && !error && currentData && currentPage?.totalElements === 0 ? (
          <EmptyState title="No hay datos para mostrar" description="Prueba con otro periodo o filtro." className="products-feedback" />
        ) : !loading && !error && currentData ? (
          <div className="table-scroll">{renderTable(currentData, kind)}</div>
        ) : !loading && error ? (
          <EmptyState title="El reporte no está disponible" description="Corrige el rango o inténtalo nuevamente." className="products-feedback" />
        ) : null}
      </Card>
      <footer className="products-pagination" aria-label="Paginación del reporte">
        <span className="products-count">{currentPage?.totalElements
          ? `${formatInteger(currentPage.totalElements)} registros`
          : loading ? 'Cargando registros…' : 'Sin registros'}</span>
        <div className="pagination-controls">
          <span>{currentPage?.totalPages ? `Página ${page + 1} de ${currentPage.totalPages}` : 'No hay páginas'}</span>
          <Button type="button" variant="secondary" disabled={loading || page <= 0}
            aria-label="Página anterior" title="Página anterior"
            onClick={() => setPage((value) => Math.max(0, value - 1))}>←</Button>
          <Button type="button" variant="secondary" disabled={loading || !currentPage || currentPage.last}
            aria-label="Página siguiente" title="Página siguiente"
            onClick={() => setPage((value) => value + 1)}>→</Button>
        </div>
      </footer>
      {toast && <Toast message={toast} onDismiss={() => setToast(undefined)} />}
    </div>
  );
}

function Summary({ data, kind }: { data: ReportResponse; kind: ReportKind }) {
  if (kind === 'sales') {
    const report = data as SalesReportResponse;
    return <section className="report-summary">
      <SummaryCard title="Total vendido" value={formatCop(report.salesTotalCop)} />
      <SummaryCard title="Pedidos" value={formatInteger(report.orderCount)} />
      <BreakdownCard title="Por estado" rows={report.statusBreakdown.map((row) => ({
        label: labelStatus(row.key), count: row.count, amount: row.amountCop,
      }))} />
      <BreakdownCard title="Por canal" rows={report.channelBreakdown.map((row) => ({
        label: row.key === 'WHATSAPP' ? 'WhatsApp' : 'Presencial', count: row.count, amount: row.amountCop,
      }))} />
    </section>;
  }
  if (kind === 'receipts') {
    const report = data as ReceiptsReportResponse;
    return <section className="report-summary">
      <SummaryCard title="Dinero recibido" value={formatCop(report.receivedTotalCop)} />
      <SummaryCard title="Pagos recibidos" value={formatInteger(report.paymentCount)} />
      <BreakdownCard title="Por método de pago" rows={report.methodBreakdown.map((row) => ({
        label: labelMethod(row.method, row.methodLabel), count: row.paymentCount, amount: row.amountCop,
      }))} />
    </section>;
  }
  if (kind === 'receivables') {
    const report = data as ReceivablesReportResponse;
    return <section className="report-summary">
      <SummaryCard title="Saldo pendiente" value={formatCop(report.totalBalanceDueCop)} />
      <SummaryCard title="Pedidos con saldo" value={formatInteger(report.orderCount)} />
      <p className="report-note report-summary-note">
        El saldo usa pagos recibidos y pedidos no cancelados creados dentro del periodo.
      </p>
    </section>;
  }
  const report = data as InventoryReportResponse;
  return <section className="report-summary">
    <SummaryCard title="Variantes" value={formatInteger(report.variantCount)} />
    <SummaryCard title="Stock bajo" value={formatInteger(report.lowStockVariantCount)} />
    <SummaryCard title="Sin existencias" value={formatInteger(report.outOfStockVariantCount)} />
  </section>;
}

function SummaryCard({ title, value }: { title: string; value: string }) {
  return <Card className="report-summary-card"><span>{title}</span><strong>{value}</strong></Card>;
}

function BreakdownCard({ title, rows }: {
  title: string;
  rows: Array<{ label: string; count: number; amount: string }>;
}) {
  return <Card className="report-breakdown-card">
    <h2>{title}</h2>
    {rows.length ? <ul>{rows.map((row) => (
      <li key={row.label}><span>{row.label}<small>{formatInteger(row.count)} registros</small></span><strong>{formatCop(row.amount)}</strong></li>
    ))}</ul> : <EmptyState title="Sin movimientos" />}
  </Card>;
}

function renderTable(data: ReportResponse, kind: ReportKind) {
  if (kind === 'sales') {
    const report = data as SalesReportResponse;
    return <table className="data-table">
      <thead><tr><th>Pedido</th><th>Cliente</th><th>Estado</th><th>Canal</th><th>Fecha</th><th>Total del pedido</th></tr></thead>
      <tbody>{report.orders.content.map((order) => <tr key={order.id}>
        <td><Link to={`/orders/${encodeURIComponent(order.id)}`}>{order.orderNumber}</Link></td>
        <td>{order.buyerNameSnapshot}</td><td><Badge tone="neutral">{labelStatus(order.status)}</Badge></td>
        <td>{order.channel === 'WHATSAPP' ? 'WhatsApp' : 'Presencial'}</td>
        <td>{formatReportDate(order.placedAt)}</td><td>{formatCop(order.totalCop)}</td>
      </tr>)}</tbody>
    </table>;
  }
  if (kind === 'receipts') {
    const report = data as ReceiptsReportResponse;
    return <table className="data-table">
      <thead><tr><th>Pedido</th><th>Cliente</th><th>Fecha de recepción</th><th>Método</th><th>Referencia</th><th>Importe recibido</th></tr></thead>
      <tbody>{report.payments.content.map((payment) => <tr key={payment.id}>
        <td>{payment.orderNumber}</td>
        <td>{payment.buyerNameSnapshot}</td><td>{formatReportDate(payment.receivedAt)}</td>
        <td>{labelMethod(payment.method, payment.methodLabel)}</td><td>{payment.reference || '—'}</td>
        <td>{formatCop(payment.amountReceivedCop)}</td>
      </tr>)}</tbody>
    </table>;
  }
  if (kind === 'receivables') {
    const report = data as ReceivablesReportResponse;
    return <table className="data-table">
      <thead><tr><th>Pedido</th><th>Cliente / contacto ocasional</th><th>Teléfono</th><th>Estado</th><th>Total</th><th>Recibido</th><th>Saldo</th></tr></thead>
      <tbody>{report.orders.content.map((order) => <tr key={order.id}>
        <td><Link to={`/orders/${encodeURIComponent(order.id)}`}>{order.orderNumber}</Link></td>
        <td>{order.buyerNameSnapshot}{!order.customerId && <small>Cliente ocasional</small>}</td>
        <td>{order.buyerPhoneSnapshot || '—'}</td><td><Badge tone="warning">{labelStatus(order.status)}</Badge></td>
        <td>{formatCop(order.totalCop)}</td><td>{formatCop(order.totalReceivedCop)}</td><td>{formatCop(order.balanceDueCop)}</td>
      </tr>)}</tbody>
    </table>;
  }
  const report = data as InventoryReportResponse;
  return <table className="data-table">
    <thead><tr><th>Producto / variante</th><th>SKU</th><th>Existencias físicas</th><th>Reservadas</th><th>Disponibles</th><th>Stock mínimo</th><th>Estado</th></tr></thead>
    <tbody>{report.variants.content.map((item) => <tr key={item.variantId}>
      <td>{item.productName}</td><td>{item.sku}</td><td>{item.quantityOnHand}</td><td>{item.quantityReserved}</td>
      <td>{item.quantityAvailable}</td><td>{item.minimumStock}</td>
      <td><Badge tone={item.stockStatus === 'SIN_EXISTENCIAS' ? 'error' : item.stockStatus === 'BAJO' ? 'warning' : 'success'}>
        {item.stockStatus === 'SIN_EXISTENCIAS' ? 'Sin existencias' : item.stockStatus === 'BAJO' ? 'Bajo' : 'Suficiente'}
      </Badge></td>
    </tr>)}</tbody>
  </table>;
}
