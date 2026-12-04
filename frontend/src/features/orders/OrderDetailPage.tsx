import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ApiError } from '../../api/ApiError';
import { Badge } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { Card } from '../../components/ui/Card';
import { Dialog } from '../../components/ui/Dialog';
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/Feedback';
import { Input } from '../../components/ui/Input';
import { Select } from '../../components/ui/Select';
import { Toast } from '../../components/ui/Toast';
import { orderService } from './orderService';
import type {
  OrderDetail,
  OrderPaymentStatus,
  OrderStatus,
  PaymentMethod,
  PaymentRecord,
  ShipmentStatus,
} from './orderTypes';

type ActionDialog = 'cancel' | 'dispatch' | 'pickup' | 'incident' | 'payment' | 'void-payment';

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
const shipmentLabels: Record<ShipmentStatus, string> = {
  PENDING: 'Pendiente',
  IN_TRANSIT: 'En tránsito',
  DELIVERED: 'Entregado',
  INCIDENT: 'Novedad',
  READY_FOR_PICKUP: 'Listo para recoger',
  PICKED_UP: 'Recogido',
  CANCELLED: 'Cancelado',
};
const paymentStatusLabels: Record<OrderPaymentStatus, string> = {
  SIN_PAGO: 'Sin pago',
  PARCIAL: 'Pago parcial',
  PAGADO: 'Pagado',
};
const paymentStatusTone: Record<OrderPaymentStatus, 'neutral' | 'warm' | 'success'> = {
  SIN_PAGO: 'neutral',
  PARCIAL: 'warm',
  PAGADO: 'success',
};
const paymentMethodLabels: Record<PaymentMethod, string> = {
  CASH: 'Efectivo',
  TRANSFER: 'Transferencia',
  NEQUI: 'Nequi',
  OTHER: 'Otro',
};
const paymentRecordStatusLabels = { RECEIVED: 'Recibido', VOIDED: 'Anulado' } as const;
const currency = new Intl.NumberFormat('es-CO', { style: 'currency', currency: 'COP', maximumFractionDigits: 0 });
const dateFormat = new Intl.DateTimeFormat('es-CO', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: 'America/Bogota',
});

function readableError(error: unknown): string {
  if (error instanceof ApiError) return error.message;
  return error instanceof Error ? error.message : 'No fue posible consultar el pedido.';
}

function formatDate(value: string | null | undefined): string {
  if (!value) return '—';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '—' : dateFormat.format(date);
}

export function OrderDetailPage() {
  const { orderId = '' } = useParams();
  const [order, setOrder] = useState<OrderDetail>();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string>();
  const [dialog, setDialog] = useState<ActionDialog | null>(null);
  const [reason, setReason] = useState('');
  const [carrierName, setCarrierName] = useState('');
  const [trackingNumber, setTrackingNumber] = useState('');
  const [pickedUpBy, setPickedUpBy] = useState('');
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod>('CASH');
  const [paymentAmount, setPaymentAmount] = useState('');
  const [paymentMethodLabel, setPaymentMethodLabel] = useState('');
  const [paymentReference, setPaymentReference] = useState('');
  const [paymentNotes, setPaymentNotes] = useState('');
  const [paymentRecordId, setPaymentRecordId] = useState('');
  const [confirmingAction, setConfirmingAction] = useState(false);
  const [busy, setBusy] = useState(false);
  const [toast, setToast] = useState<string>();

  const loadOrder = useCallback(async () => {
    if (!orderId) {
      setError('No se indicó un pedido válido.');
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(undefined);
    try {
      setOrder(await orderService.get(orderId));
    } catch (cause) {
      setError(readableError(cause));
    } finally {
      setLoading(false);
    }
  }, [orderId]);

  useEffect(() => { void loadOrder(); }, [loadOrder]);

  async function perform(action: () => Promise<unknown>, message: string) {
    setBusy(true);
    setError(undefined);
    try {
      await action();
      setDialog(null);
      setReason('');
      setCarrierName('');
      setTrackingNumber('');
      setPickedUpBy('');
      setPaymentMethod('CASH');
      setPaymentAmount('');
      setPaymentMethodLabel('');
      setPaymentReference('');
      setPaymentNotes('');
      setPaymentRecordId('');
      setConfirmingAction(false);
      setToast(message);
      await loadOrder();
    } catch (cause) {
      setError(readableError(cause));
    } finally {
      setBusy(false);
    }
  }

  async function saveDocument(type: 'order' | 'payment' | 'delivery', id: string, message: string) {
    setBusy(true);
    setError(undefined);
    try {
      const result = await window.ranik.exportDocumentPdf(type, id);
      if (result.saved) setToast(message);
    } catch (cause) {
      setError(readableError(cause));
    } finally {
      setBusy(false);
    }
  }

  function submitDialog(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!dialog) return;
    if (dialog === 'payment') {
      if (!order) return;
      const amount = Number(paymentAmount);
      if (!Number.isSafeInteger(amount) || amount <= 0) {
        return setError('El importe debe ser un número entero mayor que cero.');
      }
      if (amount > order.balanceDueCop) {
        return setError('El importe no puede superar el saldo pendiente.');
      }
      if (paymentMethod === 'OTHER' && !paymentMethodLabel.trim()) {
        return setError('Indica el nombre del método de pago.');
      }
      if (!confirmingAction) {
        setError(undefined);
        setConfirmingAction(true);
        return;
      }
      void perform(() => orderService.registerPayment(order.id, {
        method: paymentMethod,
        methodLabel: paymentMethod === 'OTHER' ? paymentMethodLabel.trim() : null,
        amountReceivedCop: amount,
        reference: paymentReference.trim() || null,
        notes: paymentNotes.trim() || null,
      }), 'Pago registrado.');
      return;
    }
    if (dialog === 'void-payment') {
      if (!paymentRecordId) return;
      if (!reason.trim()) return setError('Escribe el motivo de anulación.');
      if (!confirmingAction) {
        setError(undefined);
        setConfirmingAction(true);
        return;
      }
      void perform(
        () => orderService.voidPayment(paymentRecordId, reason.trim()),
        'Registro de pago anulado.',
      );
      return;
    }
    if (!order) return;
    if (dialog === 'cancel') {
      if (!reason.trim()) return setError('Escribe el motivo de cancelación.');
      if (!confirmingAction) {
        setError(undefined);
        setConfirmingAction(true);
        return;
      }
      void perform(() => orderService.cancel(order.id, reason.trim()), 'Pedido cancelado.');
      return;
    }
    if (!order.shipment) return;
    if (dialog === 'dispatch') {
      void perform(
        () => orderService.dispatch(order.shipment!.id, carrierName.trim(), trackingNumber.trim()),
        'Pedido despachado.',
      );
    } else if (dialog === 'pickup') {
      if (!pickedUpBy.trim()) return setError('Indica quién recibió el pedido.');
      void perform(() => orderService.pickUp(order.shipment!.id, pickedUpBy.trim()), 'Recogida registrada.');
    } else if (dialog === 'incident') {
      if (!reason.trim()) return setError('Describe la novedad del envío.');
      void perform(() => orderService.reportIncident(order.shipment!.id, reason.trim()), 'Novedad registrada.');
    }
  }

  const canCancel = order && [
    'RECIBIDO',
    'CONFIRMADO',
    'EN_PREPARACION',
    'LISTO_PARA_ENVIO',
    'LISTO_PARA_RECOGIDA',
  ].includes(order.status);

  return (
    <div className="order-detail-page">
      <Link className="back-to-products" to="/orders">← Volver a pedidos</Link>
      {loading && !order ? (
        <LoadingState title="Cargando pedido" description="Consultando los datos locales…" className="products-feedback" />
      ) : error && !order ? (
        <ErrorState title={error} className="products-error">
          <Button type="button" variant="secondary" onClick={() => void loadOrder()}>Reintentar</Button>
          <Link className="button button-quiet" to="/orders">Volver al listado</Link>
        </ErrorState>
      ) : order ? (
        <>
          {error && <ErrorState title={error} className="products-error" />}
          <header className="product-context-heading">
            <div>
              <p className="section-kicker">PEDIDO {order.orderNumber}</p>
              <h2>{order.buyerNameSnapshot}</h2>
              <p>{order.buyerPhoneSnapshot || 'Sin teléfono'} · {order.channel === 'WHATSAPP' ? 'WhatsApp' : 'Presencial'}</p>
            </div>
            <div className="order-heading-actions">
              <Badge tone={statusTone[order.status]}>{statusLabels[order.status]}</Badge>
              <Button
                type="button"
                variant="secondary"
                disabled={busy}
                onClick={() => void saveDocument('order', order.id, 'El comprobante del pedido se guardó correctamente.')}
              >
                Guardar comprobante
              </Button>
              {order.status === 'RECIBIDO' && (
                <Button disabled={busy} onClick={() => void perform(
                  () => orderService.confirm(order.id), 'Pedido confirmado y existencias reservadas.',
                )}>Confirmar pedido</Button>
              )}
              {order.status === 'CONFIRMADO' && (
                <Button disabled={busy} onClick={() => void perform(
                  () => orderService.startPreparation(order.id), 'Pedido en preparación.',
                )}>Iniciar preparación</Button>
              )}
              {order.status === 'EN_PREPARACION' && order.deliveryMode === 'HOME' && (
                <Button disabled={busy} onClick={() => void perform(
                  () => orderService.readyForShipment(order.id), 'Pedido listo para despacho.',
                )}>Listo para envío</Button>
              )}
              {order.status === 'EN_PREPARACION' && order.deliveryMode === 'PICKUP' && order.shipment && (
                <Button disabled={busy} onClick={() => void perform(
                  () => orderService.readyForPickup(order.shipment!.id), 'Pedido listo para recoger.',
                )}>Listo para recoger</Button>
              )}
              {order.status === 'LISTO_PARA_ENVIO' && <Button disabled={busy} onClick={() => setDialog('dispatch')}>Despachar</Button>}
              {order.status === 'LISTO_PARA_RECOGIDA' && <Button disabled={busy} onClick={() => setDialog('pickup')}>Registrar recogida</Button>}
              {order.status === 'ENVIADO' && order.shipment?.status === 'IN_TRANSIT' && (
                <>
                  <Button variant="secondary" disabled={busy} onClick={() => void perform(
                    () => orderService.deliver(order.shipment!.id), 'Entrega registrada.',
                  )}>Marcar entregado</Button>
                  <Button variant="quiet" disabled={busy} onClick={() => setDialog('incident')}>Registrar novedad</Button>
                </>
              )}
              {order.status === 'ENVIADO' && order.shipment?.status === 'INCIDENT' && (
                <Button disabled={busy} onClick={() => void perform(
                  () => orderService.resumeAfterIncident(order.shipment!.id), 'Envío reanudado.',
                )}>Reanudar envío</Button>
              )}
              {canCancel && <Button variant="danger" disabled={busy} onClick={() => {
                setReason('');
                setConfirmingAction(false);
                setError(undefined);
                setDialog('cancel');
              }}>Cancelar pedido</Button>}
            </div>
          </header>

          <div className="order-detail-grid">
            <Card className="product-detail-card">
              <h3>Datos del pedido</h3>
              <dl className="product-details-grid order-details-grid">
                <div><dt>Fecha de registro</dt><dd>{formatDate(order.placedAt)}</dd></div>
                <div><dt>Tipo de entrega</dt><dd>{order.deliveryMode === 'HOME' ? 'Envío a domicilio' : 'Recogida en tienda'}</dd></div>
                <div><dt>Cliente</dt><dd>{order.customerId ? 'Cliente registrado' : 'Cliente ocasional'}</dd></div>
                {order.deliveryMode === 'HOME' && <>
                  <div><dt>Recibe</dt><dd>{order.recipientNameSnapshot || '—'}</dd></div>
                  <div><dt>Teléfono de entrega</dt><dd>{order.recipientPhoneSnapshot || '—'}</dd></div>
                  <div className="order-detail-wide"><dt>Dirección</dt><dd>{order.deliveryAddressSnapshot || '—'}</dd></div>
                  <div><dt>Ciudad</dt><dd>{order.deliveryCitySnapshot || '—'}</dd></div>
                  <div><dt>Barrio</dt><dd>{order.deliveryNeighborhoodSnapshot || '—'}</dd></div>
                </>}
                <div className="order-detail-wide"><dt>Notas</dt><dd>{order.notes || '—'}</dd></div>
              </dl>
            </Card>

            <Card className="product-detail-card">
              <div className="order-payment-summary-heading">
                <h3>Resumen de pagos</h3>
                <Badge tone={paymentStatusTone[order.paymentStatus]}>
                  {paymentStatusLabels[order.paymentStatus]}
                </Badge>
              </div>
              <dl className="order-total-details">
                <div><dt>Subtotal</dt><dd>{currency.format(order.subtotalCop)}</dd></div>
                <div><dt>Envío</dt><dd>{currency.format(order.shippingCop)}</dd></div>
                <div className="order-grand-total"><dt>Total del pedido</dt><dd>{currency.format(order.totalCop)}</dd></div>
                <div><dt>Total recibido</dt><dd>{currency.format(order.totalReceivedCop)}</dd></div>
                <div className="order-balance-due"><dt>Saldo pendiente</dt><dd>{currency.format(order.balanceDueCop)}</dd></div>
              </dl>
            </Card>
          </div>


          <section className="order-history-section" aria-labelledby="order-history-title">
            <div className="inventory-history-heading">
              <div><p className="section-kicker">TRAZABILIDAD</p><h3 id="order-history-title">Historial de estados</h3></div>
            </div>
            <Card className="order-status-history">
              {order.history.map((entry) => (
                <div className="order-status-entry" key={entry.id}>
                  <span className="order-status-dot" />
                  <div>
                    <strong>{entry.fromStatus ? `${statusLabels[entry.fromStatus]} → ` : ''}{statusLabels[entry.toStatus]}</strong>
                    <small>{formatDate(entry.occurredAt)}{entry.reason ? ` · ${entry.reason}` : ''}</small>
                  </div>
                </div>
              ))}
            </Card>
          </section>

          <section className="order-history-section" aria-labelledby="order-payments-title">
            <div className="inventory-history-heading">
              <div><p className="section-kicker">RECAUDOS</p><h3 id="order-payments-title">Historial de pagos</h3></div>
              {order.balanceDueCop > 0 && order.status !== 'CANCELADO' && (
                <Button type="button" disabled={busy} onClick={() => {
                  setPaymentAmount(String(order.balanceDueCop));
                  setPaymentMethod('CASH');
                  setPaymentMethodLabel('');
                  setPaymentReference('');
                  setPaymentNotes('');
                  setConfirmingAction(false);
                  setError(undefined);
                  setDialog('payment');
                }}>
                  Registrar pago
                </Button>
              )}
            </div>
            <Card className="products-card">
              {order.payments.length === 0 ? (
                <EmptyState title="Aún no hay pagos registrados"
                  description="Registra el dinero únicamente cuando se haya recibido." />
              ) : (
                <div className="table-scroll">
                  <table className="data-table orders-table payment-history-table">
                    <thead><tr>
                      <th>Fecha</th><th>Método</th><th>Valor recibido</th><th>Estado</th><th>Referencia / motivo</th><th>Comprobante / acción</th>
                    </tr></thead>
                    <tbody>{order.payments.map((payment: PaymentRecord) => (
                      <tr key={payment.id}>
                        <td>{formatDate(payment.receivedAt)}</td>
                        <td>{payment.method === 'OTHER' ? payment.methodLabel : paymentMethodLabels[payment.method]}</td>
                        <td className="order-money">{currency.format(payment.amountReceivedCop)}</td>
                        <td><Badge tone={payment.status === 'RECEIVED' ? 'success' : 'neutral'}>
                          {paymentRecordStatusLabels[payment.status]}
                        </Badge></td>
                        <td className="payment-history-note">
                          {payment.reference || '—'}
                          {payment.voidReason && <small>Motivo: {payment.voidReason}</small>}
                          {payment.notes && <small>{payment.notes}</small>}
                        </td>
                        <td>
                          {payment.status === 'RECEIVED' && (
                            <>
                              <Button
                                type="button"
                                variant="quiet"
                                disabled={busy}
                                onClick={() => void saveDocument(
                                  'payment',
                                  payment.id,
                                  'El comprobante del pago se guardó correctamente.',
                                )}
                              >
                                Guardar comprobante
                              </Button>
                              <Button type="button" variant="quiet" disabled={busy} onClick={() => {
                                setPaymentRecordId(payment.id);
                                setReason('');
                                setConfirmingAction(false);
                                setError(undefined);
                                setDialog('void-payment');
                              }}>Anular registro erróneo</Button>
                            </>
                          )}
                        </td>
                      </tr>
                    ))}</tbody>
                  </table>
                </div>
              )}
            </Card>
          </section>

          <section className="order-history-section" aria-labelledby="order-items-title">
            <div className="inventory-history-heading">
              <div><p className="section-kicker">DETALLE</p><h3 id="order-items-title">Productos del pedido</h3></div>
              <p className="products-count">{order.items.length} productos</p>
            </div>
            <Card className="products-card">
              {order.items.length === 0 ? <EmptyState title="El pedido no tiene productos" /> : (
                <div className="table-scroll">
                  <table className="data-table orders-table">
                    <thead><tr><th>Producto</th><th>Variante</th><th>Cantidad</th><th>Precio unitario</th><th>Total</th></tr></thead>
                    <tbody>{order.items.map((item) => (
                      <tr key={item.id}>
                        <td className="category-name-cell">{item.productNameSnapshot}</td>
                        <td>{item.skuSnapshot} · {item.presentationGrams} g · {item.grindMode === 'GROUND' ? 'Molido' : 'Grano'}</td>
                        <td>{item.quantity}</td>
                        <td>{currency.format(item.unitPriceCop)}</td>
                        <td className="order-money">{currency.format(item.lineTotalCop)}</td>
                      </tr>
                    ))}</tbody>
                  </table>
                </div>
              )}
            </Card>
          </section>

          {order.shipment && (
            <Card className="product-detail-card">
              <div className="order-shipment-heading">
                <div><p className="section-kicker">ENTREGA</p><h3>Despacho / recogida</h3></div>
                <div className="order-heading-actions">
                  <Badge tone={order.shipment.status === 'DELIVERED' || order.shipment.status === 'PICKED_UP'
                    ? 'success' : order.shipment.status === 'INCIDENT' ? 'error' : 'warm'}>
                    {shipmentLabels[order.shipment.status]}
                  </Badge>
                  <Button
                    type="button"
                    variant="secondary"
                    disabled={busy}
                    onClick={() => void saveDocument(
                      'delivery',
                      order.shipment!.id,
                      'El resumen de entrega se guardó correctamente.',
                    )}
                  >
                    Guardar resumen PDF
                  </Button>
                </div>
              </div>
              <dl className="product-details-grid order-details-grid">
                <div><dt>Transportadora</dt><dd>{order.shipment.carrierName || '—'}</dd></div>
                <div><dt>Guía</dt><dd>{order.shipment.trackingNumber || '—'}</dd></div>
                <div><dt>Despachado</dt><dd>{formatDate(order.shipment.shippedAt)}</dd></div>
                <div><dt>Entregado / recogido</dt><dd>{formatDate(order.shipment.deliveredAt)}</dd></div>
                {order.shipment.pickedUpBy && <div><dt>Recibió en tienda</dt><dd>{order.shipment.pickedUpBy}</dd></div>}
                {order.shipment.notes && <div className="order-detail-wide"><dt>Notas de entrega</dt><dd>{order.shipment.notes}</dd></div>}
              </dl>
            </Card>
          )}


        </>
      ) : (
        <EmptyState title="Pedido no disponible" description="Vuelve al listado para elegir otro pedido." />
      )}

      {dialog && (
        <Dialog
          title={dialog === 'cancel' ? 'Cancelar pedido'
            : dialog === 'dispatch' ? 'Despachar pedido'
              : dialog === 'pickup' ? 'Registrar recogida'
                : dialog === 'incident' ? 'Registrar novedad'
                  : dialog === 'payment' ? confirmingAction ? 'Confirmar pago recibido' : 'Registrar pago'
                    : confirmingAction ? 'Confirmar anulación' : 'Anular registro de pago'}
          description={dialog === 'cancel'
            ? confirmingAction
              ? 'Verifica el motivo. Si no hay pagos recibidos, las reservas activas se liberarán y el envío pendiente se cancelará.'
              : 'Indica por qué se cancela el pedido. La operación requerirá una confirmación antes de ejecutarse.'
            : dialog === 'dispatch'
              ? 'Al confirmar, las reservas se consumirán y el inventario se descontará.'
              : dialog === 'payment'
                ? confirmingAction
                  ? 'Confirma que este importe ya fue recibido. El pago actualizará el saldo del pedido.'
                  : 'Registra solo dinero que ya haya sido recibido.'
                : dialog === 'void-payment'
                  ? 'Anula únicamente un registro erróneo que no represente dinero recibido. No es un reembolso.'
                  : undefined}
          onClose={busy ? () => undefined : () => {
            setDialog(null);
            setError(undefined);
            setConfirmingAction(false);
          }}
          size="regular"
        >
          <form className="order-action-form" onSubmit={submitDialog}>
            {dialog === 'cancel' && !confirmingAction && (
              <div className="field">
                <label className="field-label" htmlFor="order-cancel-reason">Motivo de cancelación</label>
                <textarea id="order-cancel-reason" className="textarea" maxLength={1000} rows={3}
                  required value={reason} onChange={(event) => setReason(event.target.value)} />
              </div>
            )}
            {dialog === 'cancel' && confirmingAction && (
              <div className="payment-confirmation-details">
                <p>La cancelación no se puede deshacer.</p>
                <p><strong>Motivo:</strong> {reason.trim()}</p>
              </div>
            )}
            {dialog === 'dispatch' && <>
              <Input label="Transportadora (opcional)" name="order-carrier" maxLength={160} value={carrierName}
                onChange={(event) => setCarrierName(event.target.value)} />
              <Input label="Número de guía (opcional)" name="order-tracking" maxLength={100} value={trackingNumber}
                onChange={(event) => setTrackingNumber(event.target.value)} />
            </>}
            {dialog === 'pickup' && <Input label="Nombre de quien recibe" name="order-picked-up-by" maxLength={160}
              required value={pickedUpBy} onChange={(event) => setPickedUpBy(event.target.value)} />}
            {dialog === 'incident' && (
              <div className="field">
                <label className="field-label" htmlFor="order-incident-reason">Descripción de la novedad</label>
                <textarea id="order-incident-reason" className="textarea" maxLength={1000} rows={3}
                  required value={reason} onChange={(event) => setReason(event.target.value)} />
              </div>
            )}
            {dialog === 'payment' && !confirmingAction && order && (
              <>
                <Select label="Método de pago" name="payment-method"
                  options={Object.entries(paymentMethodLabels).map(([value, label]) => ({ value, label }))}
                  value={paymentMethod}
                  onChange={(event) => setPaymentMethod(event.target.value as PaymentMethod)} />
                <Input label="Importe recibido (COP)" name="payment-amount" type="number" min={1}
                  max={order.balanceDueCop} step={1} required value={paymentAmount}
                  onChange={(event) => setPaymentAmount(event.target.value)} />
                {paymentMethod === 'OTHER' && (
                  <Input label="Nombre del método" name="payment-method-label" maxLength={120} required
                    value={paymentMethodLabel} onChange={(event) => setPaymentMethodLabel(event.target.value)} />
                )}
                <Input label="Referencia (opcional)" name="payment-reference" maxLength={255}
                  value={paymentReference} onChange={(event) => setPaymentReference(event.target.value)} />
                <div className="field">
                  <label className="field-label" htmlFor="payment-notes">Notas (opcional)</label>
                  <textarea id="payment-notes" className="textarea" maxLength={4000} rows={2}
                    value={paymentNotes} onChange={(event) => setPaymentNotes(event.target.value)} />
                </div>
              </>
            )}
            {dialog === 'payment' && confirmingAction && order && (
              <dl className="payment-confirmation-details">
                <div><dt>Pedido</dt><dd>{order.orderNumber}</dd></div>
                <div><dt>Método</dt><dd>{paymentMethod === 'OTHER'
                  ? paymentMethodLabel.trim() : paymentMethodLabels[paymentMethod]}</dd></div>
                <div><dt>Importe recibido</dt><dd>{currency.format(Number(paymentAmount))}</dd></div>
                <div><dt>Saldo después del pago</dt>
                  <dd>{currency.format(order.balanceDueCop - Number(paymentAmount))}</dd></div>
                {paymentReference.trim() && <div><dt>Referencia</dt><dd>{paymentReference.trim()}</dd></div>}
              </dl>
            )}
            {dialog === 'void-payment' && !confirmingAction && (
              <>
                <p className="payment-warning">
                  Confirma que el registro seleccionado no corresponde a dinero realmente recibido.
                  Los pagos reales no se pueden anular ni reembolsar desde este flujo.
                </p>
                <div className="field">
                  <label className="field-label" htmlFor="payment-void-reason">Motivo de anulación</label>
                  <textarea id="payment-void-reason" className="textarea" maxLength={1000} rows={3}
                    required value={reason} onChange={(event) => setReason(event.target.value)} />
                </div>
              </>
            )}
            {dialog === 'void-payment' && confirmingAction && (
              <div className="payment-confirmation-details">
                <p>Se conservará el registro en el historial y dejará de contar como dinero recibido.</p>
                <p><strong>Motivo:</strong> {reason.trim()}</p>
              </div>
            )}
            {error && <ErrorState title={error} />}
            <footer className="dialog-actions">
              <Button type="button" variant="quiet" disabled={busy} onClick={() => {
                if (confirmingAction) setConfirmingAction(false);
                else setDialog(null);
                setError(undefined);
              }}>{confirmingAction ? 'Volver' : 'Cancelar'}</Button>
              <Button type="submit"
                variant={dialog === 'cancel' && !confirmingAction || dialog === 'void-payment' ? 'danger' : 'primary'}
                disabled={busy}>
                {busy ? 'Guardando…' : dialog === 'cancel'
                  ? confirmingAction ? 'Confirmar cancelación' : 'Revisar cancelación'
                  : dialog === 'dispatch' ? 'Confirmar despacho'
                    : dialog === 'pickup' ? 'Registrar recogida'
                      : dialog === 'incident' ? 'Guardar novedad'
                        : dialog === 'payment'
                          ? confirmingAction ? 'Confirmar y registrar pago' : 'Revisar pago'
                          : confirmingAction ? 'Confirmar anulación' : 'Revisar anulación'}
              </Button>
            </footer>
          </form>
        </Dialog>
      )}
      {toast && <Toast message={toast} onDismiss={() => setToast(undefined)} />}
    </div>
  );
}
