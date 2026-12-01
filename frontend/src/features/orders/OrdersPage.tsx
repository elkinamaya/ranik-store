import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { ApiError } from '../../api/ApiError';
import { Badge } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { Card } from '../../components/ui/Card';
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/Feedback';
import { Input } from '../../components/ui/Input';
import { Select } from '../../components/ui/Select';
import { Toast } from '../../components/ui/Toast';
import { OrderFormDialog } from './OrderFormDialog';
import { orderService } from './orderService';
import type { OrderInput, OrderStatus, OrderSummary, Page } from './orderTypes';

const PAGE_SIZES = [10, 20, 50, 100];
const statusOptions = [
  { value: 'ALL', label: 'Todos los estados' },
  { value: 'RECIBIDO', label: 'Recibido' },
  { value: 'CONFIRMADO', label: 'Confirmado' },
  { value: 'EN_PREPARACION', label: 'En preparación' },
  { value: 'LISTO_PARA_ENVIO', label: 'Listo para envío' },
  { value: 'ENVIADO', label: 'Enviado' },
  { value: 'LISTO_PARA_RECOGIDA', label: 'Listo para recoger' },
  { value: 'ENTREGADO', label: 'Entregado' },
  { value: 'CANCELADO', label: 'Cancelado' },
];
const statusLabels: Record<OrderStatus, string> = {
  RECIBIDO: 'Recibido',
  CONFIRMADO: 'Confirmado',
  EN_PREPARACION: 'En preparación',
  LISTO_PARA_ENVIO: 'Listo para envío',
  ENVIADO: 'Enviado',
  ENTREGADO: 'Entregado',
  LISTO_PARA_RECOGIDA: 'Listo para recoger',
  CANCELADO: 'Cancelado',
};
const statusTone: Record<OrderStatus, 'neutral' | 'warm' | 'success' | 'warning' | 'error'> = {
  RECIBIDO: 'neutral',
  CONFIRMADO: 'warm',
  EN_PREPARACION: 'warm',
  LISTO_PARA_ENVIO: 'warning',
  ENVIADO: 'warning',
  ENTREGADO: 'success',
  LISTO_PARA_RECOGIDA: 'warning',
  CANCELADO: 'error',
};
const currency = new Intl.NumberFormat('es-CO', { style: 'currency', currency: 'COP', maximumFractionDigits: 0 });
const dateFormat = new Intl.DateTimeFormat('es-CO', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'America/Bogota' });
const validStatusFilters = new Set<OrderStatus>([
  'RECIBIDO', 'CONFIRMADO', 'EN_PREPARACION', 'LISTO_PARA_ENVIO',
  'ENVIADO', 'LISTO_PARA_RECOGIDA', 'ENTREGADO', 'CANCELADO',
]);

function readableError(error: unknown): string {
  return error instanceof ApiError ? error.message : 'No fue posible consultar los pedidos.';
}

export function OrdersPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const requestedStatus = searchParams.get('status');
  const [ordersPage, setOrdersPage] = useState<Page<OrderSummary>>();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string>();
  const [search, setSearch] = useState('');
  const [debouncedSearch, setDebouncedSearch] = useState('');
  const [status, setStatus] = useState<'ALL' | OrderStatus>(() =>
    requestedStatus && validStatusFilters.has(requestedStatus as OrderStatus)
      ? requestedStatus as OrderStatus
      : 'ALL');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [creating, setCreating] = useState(false);
  const [saving, setSaving] = useState(false);
  const [toast, setToast] = useState<string>();
  const requestSequence = useRef(0);

  useEffect(() => {
    const timer = window.setTimeout(() => setDebouncedSearch(search.trim()), 300);
    return () => window.clearTimeout(timer);
  }, [search]);

  const loadOrders = useCallback(async () => {
    const sequence = ++requestSequence.current;
    setLoading(true);
    setError(undefined);
    try {
      const result = await orderService.list({
        ...(debouncedSearch ? { search: debouncedSearch } : {}),
        ...(status === 'ALL' ? {} : { status }),
        page,
        size,
      });
      if (sequence !== requestSequence.current) return;
      if (result.totalPages > 0 && page >= result.totalPages) {
        setPage(result.totalPages - 1);
        return;
      }
      setOrdersPage(result);
    } catch (cause) {
      if (sequence === requestSequence.current) setError(readableError(cause));
    } finally {
      if (sequence === requestSequence.current) setLoading(false);
    }
  }, [debouncedSearch, page, size, status]);

  useEffect(() => {
    void loadOrders();
    return () => { requestSequence.current += 1; };
  }, [loadOrders]);

  async function createOrder(input: OrderInput) {
    setSaving(true);
    try {
      await orderService.create(input);
      setCreating(false);
      setToast('Pedido creado correctamente.');
      setPage(0);
      await loadOrders();
    } finally {
      setSaving(false);
    }
  }

  const rows = ordersPage?.content ?? [];
  const totalPages = ordersPage?.totalPages ?? 0;
  const totalElements = ordersPage?.totalElements ?? 0;

  return (
    <div className="orders-page">
      <section className="orders-toolbar" aria-label="Buscar y filtrar pedidos">
        <Input label="Buscar por número, cliente o teléfono" name="order-search" type="search" maxLength={160}
          placeholder="Ej. RS-… o Ana Pérez" value={search}
          onChange={(event) => { setSearch(event.target.value); setPage(0); }} />
        <Select label="Estado" name="order-status-filter" options={statusOptions} value={status}
          onChange={(event) => {
            const nextStatus = event.target.value as 'ALL' | OrderStatus;
            setStatus(nextStatus);
            setSearchParams(nextStatus === 'ALL' ? {} : { status: nextStatus }, { replace: true });
            setPage(0);
          }} />
        <div className="orders-toolbar-action">
          <Button type="button" onClick={() => setCreating(true)}>
            <span className="button-plus" aria-hidden="true">+</span> Nuevo pedido
          </Button>
        </div>
      </section>

      <p className="products-count" aria-live="polite">
        {loading ? 'Cargando pedidos…' : error ? 'Listado no disponible' : `Mostrando ${rows.length} de ${totalElements} pedidos`}
      </p>
      {error && <ErrorState title={error} className="products-error">
        <Button type="button" variant="secondary" onClick={() => void loadOrders()}>Reintentar</Button>
      </ErrorState>}

      <Card className="products-card">
        {loading ? (
          <LoadingState title="Cargando pedidos" description="Consultando los datos locales…" className="products-feedback" />
        ) : error && rows.length === 0 ? (
          <EmptyState title="No se pudo consultar el listado" description="Comprueba el servicio local e inténtalo de nuevo." className="products-feedback" />
        ) : totalElements === 0 ? (
          <EmptyState title={debouncedSearch ? 'No encontramos pedidos' : 'Aún no hay pedidos'}
            description={debouncedSearch ? 'Prueba con otro número o nombre.' : 'Crea el primer pedido para comenzar a gestionarlo.'}
            className="products-feedback" />
        ) : (
          <div className="table-scroll">
            <table className="data-table orders-table">
              <thead><tr>
                <th scope="col">Pedido</th><th scope="col">Cliente</th><th scope="col">Estado</th>
                <th scope="col">Entrega</th><th scope="col">Fecha</th><th scope="col">Total</th>
                <th scope="col" className="actions-heading">Detalle</th>
              </tr></thead>
              <tbody>
                {rows.map((order) => (
                  <tr key={order.id}>
                    <td className="category-name-cell">{order.orderNumber}</td>
                    <td>{order.buyerNameSnapshot}{order.buyerPhoneSnapshot && <small>{order.buyerPhoneSnapshot}</small>}</td>
                    <td><Badge tone={statusTone[order.status]}>{statusLabels[order.status]}</Badge></td>
                    <td>{order.deliveryMode === 'HOME' ? 'Domicilio' : 'Recogida'}</td>
                    <td>{dateFormat.format(new Date(order.placedAt))}</td>
                    <td className="order-money">{currency.format(order.totalCop)}</td>
                    <td><div className="row-actions">
                      <Link className="button button-quiet" to={`/orders/${encodeURIComponent(order.id)}`}>Ver pedido</Link>
                    </div></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <footer className="products-pagination" aria-label="Paginación de pedidos">
        <label className="page-size-control">
          <span>Filas por página</span>
          <select value={size} onChange={(event) => { setSize(Number(event.target.value)); setPage(0); }}>
            {PAGE_SIZES.map((pageSize) => <option key={pageSize} value={pageSize}>{pageSize}</option>)}
          </select>
        </label>
        <div className="pagination-controls">
          <span>{totalPages === 0 ? 'Sin páginas' : `Página ${page + 1} de ${totalPages}`}</span>
          <Button type="button" variant="secondary" disabled={loading || page <= 0}
            onClick={() => setPage((current) => Math.max(0, current - 1))}>Anterior</Button>
          <Button type="button" variant="secondary" disabled={loading || totalPages === 0 || ordersPage?.last}
            onClick={() => setPage((current) => current + 1)}>Siguiente</Button>
        </div>
      </footer>

      {creating && <OrderFormDialog saving={saving} onClose={() => setCreating(false)} onSave={createOrder} />}
      {toast && <Toast message={toast} onDismiss={() => setToast(undefined)} />}
    </div>
  );
}
