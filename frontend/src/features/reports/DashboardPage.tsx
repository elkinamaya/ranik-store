import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiError } from '../../api/ApiError';
import { Badge } from '../../components/ui/Badge';
import { Card } from '../../components/ui/Card';
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/Feedback';
import { ReportPeriodControls } from './ReportPeriodControls';
import { formatCop, formatReportDate, labelStatus } from './reportFormat';
import { isValidReportPeriod, resolveReportPeriod, type ReportPeriod } from './reportPeriods';
import { reportService } from './reportService';
import type { DashboardResponse } from './reportTypes';
import './reports.css';

function errorMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : 'No fue posible consultar el dashboard.';
}

export function DashboardPage() {
  const [period, setPeriod] = useState<ReportPeriod>(() => resolveReportPeriod('today'));
  const [data, setData] = useState<DashboardResponse>();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string>();
  const requestId = useRef(0);

  useEffect(() => {
    const request = ++requestId.current;
    if (!isValidReportPeriod(period)) {
      setData(undefined);
      setLoading(false);
      setError(undefined);
      return () => { requestId.current += 1; };
    }
    setLoading(true);
    setError(undefined);
    setData(undefined);
    void reportService.dashboard(period.from, period.to)
      .then((response) => {
        if (request === requestId.current) setData(response);
      })
      .catch((cause: unknown) => {
        if (request === requestId.current) setError(errorMessage(cause));
      })
      .finally(() => {
        if (request === requestId.current) setLoading(false);
      });
    return () => { requestId.current += 1; };
  }, [period]);

  return (
    <div className="reports-page">
      <ReportPeriodControls period={period} onChange={setPeriod} />
      {!isValidReportPeriod(period) && <ErrorState title="Rango de fechas no válido"
        description="La fecha inicial no puede ser posterior a la fecha final." />}
      {error && <ErrorState title={error} />}

      <section className="report-metrics" aria-label="Indicadores del periodo" aria-busy={loading}>
        <MetricCard title="Pedidos" value={data ? data.orderCount.toLocaleString('es-CO') : '—'} detail="Pedidos creados en el periodo" />
        <MetricCard title="Ventas" value={data ? formatCop(data.salesTotalCop) : '—'} detail="Pedidos no cancelados, por fecha de creación" />
        <MetricCard title="Recaudo" value={data ? formatCop(data.receivedTotalCop) : '—'} detail="Pagos recibidos en el periodo" />
        <MetricCard title="Por cobrar" value={data ? formatCop(data.receivableTotalCop) : '—'} detail="Saldo de pedidos creados en el periodo" />
      </section>

      {loading && <LoadingState title="Actualizando indicadores" description="Consultando la información local." />}
      <section className="dashboard-lower-grid">
        <Card className="report-card">
          <div className="report-card-heading">
            <div><p className="section-kicker">ACTIVIDAD</p><h2>Pedidos por atender</h2></div>
            <Link className="button button-quiet" to="/orders?status=RECIBIDO">Ver pendientes</Link>
          </div>
          {data?.openOrders.length ? (
            <div className="table-scroll"><table className="data-table">
              <thead><tr><th>Pedido</th><th>Cliente</th><th>Estado</th><th>Fecha</th><th>Total</th></tr></thead>
              <tbody>{data.openOrders.map((order) => (
                <tr key={order.id}>
                  <td><Link to={`/orders/${encodeURIComponent(order.id)}`}>{order.orderNumber}</Link></td>
                  <td>{order.buyerNameSnapshot}</td>
                  <td><Badge tone="warm">{labelStatus(order.status)}</Badge></td>
                  <td>{formatReportDate(order.placedAt)}</td>
                  <td>{formatCop(order.totalCop)}</td>
                </tr>
              ))}</tbody>
            </table></div>
          ) : !loading && !error && data && <EmptyState title="Sin pedidos abiertos en este periodo" />}
          {error && !data && <EmptyState title="Actividad no disponible" description="Reintenta cuando el servicio local esté disponible." />}
          <div className="dashboard-order-counts">
            <span>Pendientes <strong>{data?.pendingOrderCount ?? '—'}</strong></span>
            <span>En proceso <strong>{data?.inProgressOrderCount ?? '—'}</strong></span>
          </div>
        </Card>

        <Card className="report-card">
          <div className="report-card-heading">
            <div><p className="section-kicker">INVENTARIO</p><h2>Alertas de existencias</h2></div>
            <Link className="button button-quiet" to="/reports?type=inventory">Ver reporte</Link>
          </div>
          <p className="report-note">Estado actual: disponibles después de reservas activas.</p>
          {data?.stockAlerts.length ? (
            <ul className="stock-alert-list">{data.stockAlerts.map((item) => (
              <li key={item.variantId}>
                <div><strong>{item.productName}</strong><small>{item.sku} · mínimo {item.minimumStock}</small></div>
                <Badge tone={item.stockStatus === 'SIN_EXISTENCIAS' ? 'error' : 'warning'}>
                  {item.stockStatus === 'SIN_EXISTENCIAS' ? 'Agotado' : `${item.quantityAvailable} disponibles`}
                </Badge>
              </li>
            ))}</ul>
          ) : !loading && !error && data && <EmptyState title="Sin alertas de stock bajo" />}
          <div className="dashboard-order-counts">
            <span>Stock bajo <strong>{data?.lowStockVariantCount ?? '—'}</strong></span>
            <span>Agotados <strong>{data?.outOfStockVariantCount ?? '—'}</strong></span>
          </div>
        </Card>
      </section>
    </div>
  );
}

function MetricCard({ title, value, detail }: { title: string; value: string; detail: string }) {
  return <Card className="report-metric-card">
    <span>{title}</span>
    <strong>{value}</strong>
    <small>{detail}</small>
  </Card>;
}
