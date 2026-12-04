import { useCallback, useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiError } from '../../api/ApiError';
import { Badge } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { Card } from '../../components/ui/Card';
import { Dialog } from '../../components/ui/Dialog';
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/Feedback';
import { Input } from '../../components/ui/Input';
import { Select } from '../../components/ui/Select';
import { Toast } from '../../components/ui/Toast';
import { CustomerFormDialog } from './CustomerFormDialog';
import { customerService } from './customerService';
import type { Customer, CustomerInput, CustomerPage, CustomerStatusFilter } from './customerTypes';

const PAGE_SIZES = [10, 20, 50, 100];
const statusOptions = [
  { value: 'ALL', label: 'Todos los estados' },
  { value: 'ACTIVE', label: 'Activos' },
  { value: 'INACTIVE', label: 'Inactivos' },
];

function readableError(error: unknown): string {
  if (error instanceof ApiError) return error.message;
  return 'No fue posible consultar los clientes. Intenta de nuevo.';
}

function formatDate(value: string): string {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return new Intl.DateTimeFormat('es-CO', { dateStyle: 'medium' }).format(date);
}

type CustomerDialog = { mode: 'create' } | { mode: 'edit'; customer: Customer } | { mode: 'status'; customer: Customer };

export function CustomersPage() {
  const [customerPage, setCustomerPage] = useState<CustomerPage>();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string>();
  const [search, setSearch] = useState('');
  const [debouncedSearch, setDebouncedSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<CustomerStatusFilter>('ALL');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [dialog, setDialog] = useState<CustomerDialog | null>(null);
  const [saving, setSaving] = useState(false);
  const [changingStatus, setChangingStatus] = useState(false);
  const [loadingEditId, setLoadingEditId] = useState<string>();
  const [toast, setToast] = useState<string>();
  const requestSequence = useRef(0);

  useEffect(() => {
    const timer = window.setTimeout(() => setDebouncedSearch(search.trim()), 300);
    return () => window.clearTimeout(timer);
  }, [search]);

  const loadCustomers = useCallback(async () => {
    const sequence = ++requestSequence.current;
    setLoading(true);
    setError(undefined);
    try {
      const result = await customerService.list({
        ...(debouncedSearch ? { search: debouncedSearch } : {}),
        ...(statusFilter === 'ALL' ? {} : { active: statusFilter === 'ACTIVE' }),
        page,
        size,
      });
      if (sequence !== requestSequence.current) return;
      if (result.totalPages > 0 && page >= result.totalPages) {
        setPage(result.totalPages - 1);
        return;
      }
      setCustomerPage(result);
    } catch (cause) {
      if (sequence === requestSequence.current) setError(readableError(cause));
    } finally {
      if (sequence === requestSequence.current) setLoading(false);
    }
  }, [debouncedSearch, page, size, statusFilter]);

  useEffect(() => {
    void loadCustomers();
    return () => { requestSequence.current += 1; };
  }, [loadCustomers]);

  async function saveCustomer(value: CustomerInput) {
    if (!dialog || dialog.mode === 'status') return;
    setSaving(true);
    try {
      if (dialog.mode === 'create') {
        await customerService.create(value);
        setToast('Cliente creado correctamente.');
        setPage(0);
      } else {
        await customerService.update(dialog.customer.id, value);
        setToast('Cambios guardados correctamente.');
      }
      setDialog(null);
      await loadCustomers();
    } finally {
      setSaving(false);
    }
  }

  async function openEdit(customer: Customer) {
    setLoadingEditId(customer.id);
    try {
      const current = await customerService.get(customer.id);
      setDialog({ mode: 'edit', customer: current });
    } catch (cause) {
      setError(readableError(cause));
    } finally {
      setLoadingEditId(undefined);
    }
  }

  async function toggleStatus(customer: Customer) {
    if (customer.active) {
      setDialog({ mode: 'status', customer });
      return;
    }
    try {
      await customerService.setActive(customer.id, true);
      setToast('Cliente activado.');
      await loadCustomers();
    } catch (cause) {
      setError(readableError(cause));
    }
  }

  async function deactivateCustomer() {
    if (!dialog || dialog.mode !== 'status') return;
    setChangingStatus(true);
    try {
      await customerService.setActive(dialog.customer.id, false);
      setDialog(null);
      setToast('Cliente desactivado.');
      await loadCustomers();
    } catch (cause) {
      setError(readableError(cause));
      setDialog(null);
    } finally {
      setChangingStatus(false);
    }
  }

  const rows = customerPage?.content ?? [];
  const totalElements = customerPage?.totalElements ?? 0;
  const totalPages = customerPage?.totalPages ?? 0;

  return (
    <div className="customers-page">
      <section className="customers-toolbar" aria-label="Buscar y filtrar clientes">
        <Input
          label="Buscar por nombre o teléfono"
          name="customer-search"
          type="search"
          maxLength={160}
          placeholder="Ej. Ana Pérez o 300 123 4567"
          value={search}
          onChange={(event) => {
            setSearch(event.target.value);
            setPage(0);
          }}
        />
        <Select
          label="Estado"
          name="customer-status-filter"
          options={statusOptions}
          value={statusFilter}
          onChange={(event) => {
            setStatusFilter(event.target.value as CustomerStatusFilter);
            setPage(0);
          }}
        />
        <div className="customers-toolbar-action">
          <Button type="button" onClick={() => setDialog({ mode: 'create' })}>
            <span className="button-plus" aria-hidden="true">+</span> Agregar cliente
          </Button>
        </div>
      </section>

      <p className="products-count" aria-live="polite">
        {loading ? 'Cargando clientes…' : error ? 'Listado no disponible' : `Mostrando ${rows.length} de ${totalElements} clientes`}
      </p>

      {error && (
        <ErrorState title={error} className="products-error">
          <Button type="button" variant="secondary" onClick={() => void loadCustomers()}>Reintentar</Button>
        </ErrorState>
      )}

      <Card className="products-card">
        {loading ? (
          <LoadingState title="Cargando clientes" description="Consultando los datos locales…" className="products-feedback" />
        ) : error && rows.length === 0 ? (
          <EmptyState title="No se pudo consultar el listado" description="Comprueba el servicio local e inténtalo de nuevo." className="products-feedback" />
        ) : totalElements === 0 ? (
          <EmptyState
            title={debouncedSearch ? 'No encontramos coincidencias' : 'Aún no hay clientes'}
            description={debouncedSearch ? 'Prueba con otro nombre o teléfono.' : 'Registra un cliente para guardar sus datos de contacto.'}
            className="products-feedback"
          />
        ) : rows.length === 0 ? (
          <EmptyState title="Esta página no tiene clientes" description="Vuelve a la página anterior o ajusta la búsqueda." className="products-feedback" />
        ) : (
          <div className="table-scroll">
            <table className="data-table customers-table">
              <thead><tr>
                <th scope="col">Nombre</th>
                <th scope="col">Teléfono</th>
                <th scope="col">Correo</th>
                <th scope="col">Estado</th>
                <th scope="col">Registrado</th>
                <th scope="col" className="actions-heading">Acciones</th>
              </tr></thead>
              <tbody>
                {rows.map((customer) => (
                  <tr key={customer.id}>
                    <td className="category-name-cell">{customer.name}</td>
                    <td>{customer.phoneDisplay}</td>
                    <td>{customer.email?.trim() || '—'}</td>
                    <td><Badge tone={customer.active ? 'success' : 'neutral'}>{customer.active ? 'Activo' : 'Inactivo'}</Badge></td>
                    <td>{formatDate(customer.createdAt)}</td>
                    <td>
                      <div className="row-actions">
                        <Link className="button button-quiet" to={`/customers/${encodeURIComponent(customer.id)}`}>Ver</Link>
                        <Button type="button" variant="quiet" disabled={loadingEditId === customer.id}
                          onClick={() => void openEdit(customer)}>
                          {loadingEditId === customer.id ? 'Cargando…' : 'Editar'}
                        </Button>
                        <Button type="button" variant="quiet" onClick={() => void toggleStatus(customer)}>
                          {customer.active ? 'Desactivar' : 'Activar'}
                        </Button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <footer className="products-pagination" aria-label="Paginación de clientes">
        <label className="page-size-control">
          <span>Filas por página</span>
          <select value={size} onChange={(event) => { setSize(Number(event.target.value)); setPage(0); }}>
            {PAGE_SIZES.map((pageSize) => <option key={pageSize} value={pageSize}>{pageSize}</option>)}
          </select>
        </label>
        <div className="pagination-controls">
          <span>{totalPages === 0 ? 'No hay páginas' : `Página ${page + 1} de ${totalPages}`}</span>
          <Button type="button" variant="secondary" disabled={loading || page <= 0}
            aria-label="Página anterior" title="Página anterior"
            onClick={() => setPage((current) => Math.max(0, current - 1))}>←</Button>
          <Button type="button" variant="secondary" disabled={loading || totalPages === 0 || customerPage?.last}
            aria-label="Página siguiente" title="Página siguiente"
            onClick={() => setPage((current) => current + 1)}>→</Button>
        </div>
      </footer>

      {dialog?.mode !== 'status' && dialog && (
        <CustomerFormDialog
          key={dialog.mode === 'edit' ? dialog.customer.id : 'new-customer'}
          customer={dialog.mode === 'edit' ? dialog.customer : undefined}
          saving={saving}
          onClose={() => setDialog(null)}
          onSave={saveCustomer}
        />
      )}

      {dialog?.mode === 'status' && (
        <Dialog
          title="Desactivar cliente"
          description={`¿Quieres desactivar a “${dialog.customer.name}”?`}
          onClose={changingStatus ? () => undefined : () => setDialog(null)}
          size="small"
        >
          <div className="confirm-dialog-content">
            <p>El cliente permanecerá guardado y podrás volver a activarlo más adelante.</p>
            <div className="dialog-actions">
              <Button type="button" variant="quiet" disabled={changingStatus} onClick={() => setDialog(null)}>Cancelar</Button>
              <Button type="button" variant="danger" disabled={changingStatus} onClick={() => void deactivateCustomer()}>
                {changingStatus ? 'Desactivando…' : 'Desactivar cliente'}
              </Button>
            </div>
          </div>
        </Dialog>
      )}

      {toast && <Toast message={toast} onDismiss={() => setToast(undefined)} />}
    </div>
  );
}
