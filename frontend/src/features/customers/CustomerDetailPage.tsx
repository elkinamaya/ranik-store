import { useCallback, useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { ApiError } from '../../api/ApiError';
import { Badge } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { Card } from '../../components/ui/Card';
import { Dialog } from '../../components/ui/Dialog';
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/Feedback';
import { Toast } from '../../components/ui/Toast';
import { CustomerFormDialog } from './CustomerFormDialog';
import { customerService } from './customerService';
import type { Customer, CustomerInput } from './customerTypes';

function readableError(error: unknown): string {
  if (error instanceof ApiError) return error.message;
  return 'No fue posible consultar este cliente.';
}

function formatDate(value: string): string {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return new Intl.DateTimeFormat('es-CO', { dateStyle: 'medium', timeStyle: 'short' }).format(date);
}

export function CustomerDetailPage() {
  const { customerId } = useParams();
  const navigate = useNavigate();
  const [customer, setCustomer] = useState<Customer>();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string>();
  const [editing, setEditing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [confirmingDeactivation, setConfirmingDeactivation] = useState(false);
  const [changingStatus, setChangingStatus] = useState(false);
  const [toast, setToast] = useState<string>();

  const loadCustomer = useCallback(async () => {
    if (!customerId) {
      setError('No se indicó un cliente válido.');
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(undefined);
    try {
      setCustomer(await customerService.get(customerId));
    } catch (cause) {
      setError(readableError(cause));
    } finally {
      setLoading(false);
    }
  }, [customerId]);

  useEffect(() => { void loadCustomer(); }, [loadCustomer]);

  async function saveCustomer(value: CustomerInput) {
    if (!customer) return;
    setSaving(true);
    try {
      setCustomer(await customerService.update(customer.id, value));
      setEditing(false);
      setToast('Cambios guardados correctamente.');
    } finally {
      setSaving(false);
    }
  }

  async function setActive(active: boolean) {
    if (!customer) return;
    setChangingStatus(true);
    try {
      setCustomer(await customerService.setActive(customer.id, active));
      setConfirmingDeactivation(false);
      setToast(active ? 'Cliente activado.' : 'Cliente desactivado.');
    } catch (cause) {
      setError(readableError(cause));
      setConfirmingDeactivation(false);
    } finally {
      setChangingStatus(false);
    }
  }

  return (
    <div className="customer-detail-page">
      <Link className="back-to-products" to="/customers">← Volver a clientes</Link>
      {loading ? (
        <LoadingState title="Cargando cliente" description="Consultando los datos locales…" className="products-feedback" />
      ) : error && !customer ? (
        <ErrorState title={error} className="products-error">
          <Button type="button" variant="secondary" onClick={() => void loadCustomer()}>Reintentar</Button>
          <Button type="button" variant="quiet" onClick={() => navigate('/customers')}>Volver al listado</Button>
        </ErrorState>
      ) : customer ? (
        <>
          {error && <ErrorState title={error} className="products-error" />}
          <section className="product-context-heading">
            <div>
              <p className="section-kicker">CLIENTE</p>
              <h2>{customer.name}</h2>
              <p>Información de contacto y estado del cliente.</p>
            </div>
            <div className="product-heading-actions">
              <Badge tone={customer.active ? 'success' : 'neutral'}>{customer.active ? 'Activo' : 'Inactivo'}</Badge>
              <Button type="button" variant="secondary" onClick={() => setEditing(true)}>Editar</Button>
              {customer.active ? (
                <Button type="button" variant="danger" onClick={() => setConfirmingDeactivation(true)}>Desactivar</Button>
              ) : (
                <Button type="button" onClick={() => void setActive(true)}>Activar</Button>
              )}
            </div>
          </section>
          <Card className="product-detail-card">
            <h3>Datos de contacto</h3>
            <dl className="product-details-grid">
              <div><dt>Nombre</dt><dd>{customer.name}</dd></div>
              <div><dt>Teléfono / WhatsApp</dt><dd>{customer.phoneDisplay}</dd></div>
              <div><dt>Correo electrónico</dt><dd>{customer.email?.trim() || '—'}</dd></div>
              <div className="product-detail-wide"><dt>Dirección habitual</dt><dd>{customer.address?.trim() || '—'}</dd></div>
              <div><dt>Ciudad</dt><dd>{customer.city?.trim() || '—'}</dd></div>
              <div><dt>Barrio</dt><dd>{customer.neighborhood?.trim() || '—'}</dd></div>
              <div><dt>Registrado</dt><dd>{formatDate(customer.createdAt)}</dd></div>
              <div><dt>Última actualización</dt><dd>{formatDate(customer.updatedAt)}</dd></div>
            </dl>
          </Card>
        </>
      ) : (
        <EmptyState title="Cliente no disponible" description="Vuelve al listado para elegir otro cliente." />
      )}

      {editing && customer && (
        <CustomerFormDialog
          key={customer.id}
          customer={customer}
          saving={saving}
          onClose={() => setEditing(false)}
          onSave={saveCustomer}
        />
      )}

      {confirmingDeactivation && customer && (
        <Dialog
          title="Desactivar cliente"
          description={`¿Quieres desactivar a “${customer.name}”?`}
          onClose={changingStatus ? () => undefined : () => setConfirmingDeactivation(false)}
          size="small"
        >
          <div className="confirm-dialog-content">
            <p>El cliente permanecerá guardado y podrás volver a activarlo más adelante.</p>
            <div className="dialog-actions">
              <Button type="button" variant="quiet" disabled={changingStatus} onClick={() => setConfirmingDeactivation(false)}>Cancelar</Button>
              <Button type="button" variant="danger" disabled={changingStatus} onClick={() => void setActive(false)}>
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
