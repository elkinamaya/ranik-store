import { useEffect, useMemo, useRef, useState, type FormEvent } from 'react';
import { ApiError } from '../../api/ApiError';
import { customerService } from '../customers/customerService';
import type { Customer } from '../customers/customerTypes';
import { Button } from '../../components/ui/Button';
import { ErrorState } from '../../components/ui/Feedback';
import { Input } from '../../components/ui/Input';
import { orderService } from './orderService';
import type { DeliveryMode, OrderChannel, OrderInput, VariantOption } from './orderTypes';

interface OrderFormProps {
  saving: boolean;
  onClose: () => void;
  onSave: (value: OrderInput) => Promise<void>;
}

type BuyerMode = 'REGISTERED' | 'OCCASIONAL';
interface OrderLineDraft {
  variant: VariantOption;
  quantity: string;
}

const currency = new Intl.NumberFormat('es-CO', {
  style: 'currency',
  currency: 'COP',
  maximumFractionDigits: 0,
});

export function OrderForm({ saving, onClose, onSave }: OrderFormProps) {
  const [buyerMode, setBuyerMode] = useState<BuyerMode>('OCCASIONAL');
  const [customers, setCustomers] = useState<Customer[]>([]);
  const [customerSearch, setCustomerSearch] = useState('');
  const [customerId, setCustomerId] = useState('');
  const [buyerName, setBuyerName] = useState('');
  const [buyerPhone, setBuyerPhone] = useState('');
  const [channel, setChannel] = useState<OrderChannel>('WHATSAPP');
  const [deliveryMode, setDeliveryMode] = useState<DeliveryMode>('HOME');
  const [shippingCop, setShippingCop] = useState('0');
  const [recipientName, setRecipientName] = useState('');
  const [recipientPhone, setRecipientPhone] = useState('');
  const [deliveryAddress, setDeliveryAddress] = useState('');
  const [deliveryCity, setDeliveryCity] = useState('');
  const [deliveryNeighborhood, setDeliveryNeighborhood] = useState('');
  const [notes, setNotes] = useState('');
  const [variantSearch, setVariantSearch] = useState('');
  const [variants, setVariants] = useState<VariantOption[]>([]);
  const [lines, setLines] = useState<OrderLineDraft[]>([]);
  const [error, setError] = useState<string>();
  const [loadingOptions, setLoadingOptions] = useState(false);
  const customerSequence = useRef(0);
  const variantSequence = useRef(0);

  useEffect(() => {
    const timer = window.setTimeout(async () => {
      const normalizedSearch = customerSearch.trim();
      if (!normalizedSearch) {
        setCustomers([]);
        return;
      }
      const sequence = ++customerSequence.current;
      try {
        const page = await customerService.list({
          search: normalizedSearch,
          active: true,
          page: 0,
          size: 20,
        });
        if (sequence === customerSequence.current) setCustomers(page.content);
      } catch {
        if (sequence === customerSequence.current) setError('No fue posible consultar los clientes registrados.');
      }
    }, 250);
    return () => window.clearTimeout(timer);
  }, [customerSearch]);

  useEffect(() => {
    const timer = window.setTimeout(async () => {
      const normalizedSearch = variantSearch.trim();
      if (!normalizedSearch) {
        setVariants([]);
        setLoadingOptions(false);
        return;
      }
      const sequence = ++variantSequence.current;
      setLoadingOptions(true);
      try {
        const page = await orderService.variants(normalizedSearch, 0);
        if (sequence === variantSequence.current) setVariants(page.content);
      } catch (cause) {
        if (sequence === variantSequence.current) {
          setError(cause instanceof ApiError ? cause.message : 'No fue posible consultar el catálogo.');
        }
      } finally {
        if (sequence === variantSequence.current) setLoadingOptions(false);
      }
    }, 250);
    return () => window.clearTimeout(timer);
  }, [variantSearch]);

  const subtotal = useMemo(
    () => lines.reduce((total, line) => total + line.variant.priceCop * (Number(line.quantity) || 0), 0),
    [lines],
  );
  const customerPageHasSelection = customers.some((customer) => customer.id === customerId);

  function addVariant(variant: VariantOption) {
    const existing = lines.find((line) => line.variant.variantId === variant.variantId);
    if (existing) {
      const quantity = (Number(existing.quantity) || 0) + 1;
      if (quantity > 2_147_483_647) {
        setError('La cantidad supera el máximo permitido por producto.');
        return;
      }
      setLines((current) => current.map((line) => line === existing
        ? { ...line, quantity: String(quantity) }
        : line));
    } else {
      setLines((current) => [...current, { variant, quantity: '' }]);
    }
    setError(undefined);
  }

  function updateQuantity(variantId: string, value: string) {
    if (!/^\d*$/.test(value)) return;
    setLines((current) => current.map((line) =>
      line.variant.variantId === variantId ? { ...line, quantity: value } : line));
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(undefined);
    if (buyerMode === 'REGISTERED' && (!customerId || !customerPageHasSelection)) {
      setError('Selecciona un cliente registrado activo.');
      return;
    }
    if (buyerMode === 'OCCASIONAL' && !buyerName.trim()) {
      setError('Escribe el nombre del cliente ocasional.');
      return;
    }
    if (lines.length === 0) {
      setError('Agrega al menos una variante al pedido.');
      return;
    }
    for (const line of lines) {
      const quantity = Number(line.quantity);
      if (!/^[0-9]+$/.test(line.quantity)
          || !Number.isSafeInteger(quantity)
          || quantity <= 0
          || quantity > 2_147_483_647) {
        setError(`Ingresa una cantidad entera mayor que cero para ${line.variant.sku}.`);
        return;
      }
    }
    const shipping = deliveryMode === 'PICKUP' ? 0 : Number(shippingCop);
    if (!Number.isSafeInteger(shipping) || shipping < 0) {
      setError('El costo de envío debe ser un valor entero no negativo.');
      return;
    }
    if (deliveryMode === 'HOME' && (!recipientName.trim() || !deliveryAddress.trim())) {
      setError('Completa el nombre de quien recibe y la dirección de entrega.');
      return;
    }
    try {
      await onSave({
        customerId: buyerMode === 'REGISTERED' ? customerId : null,
        buyerName: buyerMode === 'OCCASIONAL' ? buyerName.trim() : null,
        buyerPhone: buyerMode === 'OCCASIONAL' ? buyerPhone.trim() || null : null,
        channel,
        deliveryMode,
        shippingCop: shipping,
        recipientName: deliveryMode === 'HOME' ? recipientName.trim() : null,
        recipientPhone: deliveryMode === 'HOME' ? recipientPhone.trim() || null : null,
        deliveryAddress: deliveryMode === 'HOME' ? deliveryAddress.trim() : null,
        deliveryCity: deliveryMode === 'HOME' ? deliveryCity.trim() || null : null,
        deliveryNeighborhood: deliveryMode === 'HOME' ? deliveryNeighborhood.trim() || null : null,
        notes: notes.trim() || null,
        items: lines.map((line) => ({
          variantId: line.variant.variantId,
          quantity: Number(line.quantity),
        })),
      });
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'No fue posible guardar el pedido.');
    }
  }

  return (
    <section className="order-create-panel" aria-labelledby="order-create-heading">
      <header className="order-create-heading">
        <div>
          <h2 id="order-create-heading">Datos del pedido</h2>
          <p>Completa la información del cliente, la entrega y los productos.</p>
        </div>
      </header>
      <form className="order-form" onSubmit={(event) => void submit(event)} noValidate>
        {error && <ErrorState title={error} />}

        <section className="order-form-section">
          <div className="order-form-section-heading">
            <h3>Cliente y entrega</h3>
            <p>Selecciona un cliente guardado o registra un cliente ocasional para este pedido.</p>
          </div>
          <div className="order-form-grid">
            <label className="field">
              <span className="field-label">Tipo de cliente</span>
              <select className="select" value={buyerMode} onChange={(event) => {
                setBuyerMode(event.target.value as BuyerMode);
                setCustomerId('');
                setBuyerName('');
                setBuyerPhone('');
                setRecipientName('');
                setRecipientPhone('');
                setDeliveryAddress('');
                setDeliveryCity('');
                setDeliveryNeighborhood('');
                setError(undefined);
              }}>
                <option value="OCCASIONAL">Cliente ocasional</option>
                <option value="REGISTERED">Cliente registrado</option>
              </select>
            </label>
            {buyerMode === 'REGISTERED' ? (
              <>
                <Input label="Buscar cliente" name="order-customer-search" value={customerSearch}
                  onChange={(event) => {
                    setCustomerSearch(event.target.value);
                    setCustomerId('');
                  }} placeholder="Nombre o teléfono" />
                <label className="field order-field-wide">
                  <span className="field-label">Coincidencias</span>
                  <select className="select" value={customerId} onChange={(event) => {
                    const nextId = event.target.value;
                    setCustomerId(nextId);
                    const selected = customers.find((customer) => customer.id === nextId);
                    if (selected) {
                      setBuyerName(selected.name);
                      setBuyerPhone(selected.phoneDisplay);
                      setRecipientName(selected.name);
                      setRecipientPhone(selected.phoneDisplay);
                      setDeliveryAddress(selected.address ?? '');
                      setDeliveryCity(selected.city ?? '');
                      setDeliveryNeighborhood(selected.neighborhood ?? '');
                    }
                  }}>
                    <option value="">Selecciona una coincidencia</option>
                    {customers.map((customer) => (
                      <option key={customer.id} value={customer.id}>{customer.name} · {customer.phoneDisplay}</option>
                    ))}
                  </select>
                </label>
              </>
            ) : (
              <>
                <Input label="Nombre" name="order-buyer-name" maxLength={160} required autoFocus
                  value={buyerName} onChange={(event) => setBuyerName(event.target.value)} />
                <Input label="Teléfono / WhatsApp (opcional)" name="order-buyer-phone" type="tel" maxLength={40}
                  value={buyerPhone} onChange={(event) => setBuyerPhone(event.target.value)} />
              </>
            )}
            <label className="field">
              <span className="field-label">Canal</span>
              <select className="select" value={channel} onChange={(event) => setChannel(event.target.value as OrderChannel)}>
                <option value="WHATSAPP">WhatsApp</option>
                <option value="PRESENCIAL">Presencial</option>
              </select>
            </label>
            <label className="field">
              <span className="field-label">Entrega</span>
              <select className="select" value={deliveryMode} onChange={(event) => {
                const next = event.target.value as DeliveryMode;
                setDeliveryMode(next);
                if (next === 'PICKUP') setShippingCop('0');
              }}>
                <option value="HOME">Envío a domicilio</option>
                <option value="PICKUP">Recogida en tienda</option>
              </select>
            </label>
            {deliveryMode === 'HOME' && (
              <>
                <Input label="Costo de envío (COP)" name="order-shipping-cop" type="number" min={0} step={1}
                  value={shippingCop} onChange={(event) => setShippingCop(event.target.value)} />
                <Input label="Nombre de quien recibe" name="order-recipient-name" maxLength={160} required
                  value={recipientName} onChange={(event) => setRecipientName(event.target.value)} />
                <Input label="Teléfono de quien recibe (opcional)" name="order-recipient-phone" type="tel" maxLength={40}
                  value={recipientPhone} onChange={(event) => setRecipientPhone(event.target.value)} />
                <Input label="Ciudad" name="order-delivery-city" maxLength={160}
                  value={deliveryCity} onChange={(event) => setDeliveryCity(event.target.value)} />
                <Input label="Barrio" name="order-delivery-neighborhood" maxLength={160}
                  value={deliveryNeighborhood} onChange={(event) => setDeliveryNeighborhood(event.target.value)} />
                <Input label="Dirección de entrega" name="order-delivery-address" maxLength={160}
                  value={deliveryAddress} onChange={(event) => setDeliveryAddress(event.target.value)} />                  
              </>
            )}
            <div className="field order-field-wide">
              <label className="field-label" htmlFor="order-notes">Notas (opcional)</label>
              <textarea id="order-notes" className="textarea" maxLength={4000} rows={2}
                value={notes} onChange={(event) => setNotes(event.target.value)} />
            </div>
          </div>
        </section>

        <section className="order-form-section">
          <div className="order-form-section-heading">
            <h3>Productos</h3>
            <p>La disponibilidad definitiva se valida al confirmar el pedido.</p>
          </div>
          <Input label="Buscar variante" name="order-variant-search" type="search" maxLength={160}
            placeholder="Nombre del producto o SKU" value={variantSearch}
            onChange={(event) => setVariantSearch(event.target.value)} />
          {loadingOptions ? <p className="field-hint">Consultando variantes activas…</p> : (
            <div className="order-variant-options">
              {variants.map((variant) => (
                <div className="order-variant-option" key={variant.variantId}>
                  <div>
                    <strong>{variant.productName}</strong>
                    <small>{variant.sku} · {variant.presentationGrams} g · {currency.format(variant.priceCop)}</small>
                    <small>Disponible: {variant.quantityAvailable}</small>
                  </div>
                  <Button type="button" variant="secondary" onClick={() => addVariant(variant)}>Agregar</Button>
                </div>
              ))}
              {variants.length === 0 && <p className="field-hint">No hay variantes activas que coincidan.</p>}
            </div>
          )}
          {lines.length > 0 && (
            <div className="table-scroll">
              <table className="data-table order-lines-table">
                <thead><tr><th>Producto</th><th>Cantidad</th><th>Total</th><th /></tr></thead>
                <tbody>
                  {lines.map((line) => (
                    <tr key={line.variant.variantId}>
                      <td><strong>{line.variant.productName}</strong><small>{line.variant.sku}</small></td>
                      <td><input aria-label={`Cantidad ${line.variant.sku}`} className="input order-quantity"
                        type="text" inputMode="numeric" pattern="[0-9]*" maxLength={10}
                        value={line.quantity} onFocus={(event) => event.currentTarget.select()}
                        onChange={(event) => updateQuantity(line.variant.variantId, event.target.value)} /></td>
                      <td>{currency.format(line.variant.priceCop * (Number(line.quantity) || 0))}</td>
                      <td><Button type="button" variant="quiet" aria-label={`Quitar ${line.variant.sku}`}
                        onClick={() => setLines((current) => current.filter((entry) => entry !== line))}>Quitar</Button></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          <div className="order-total-preview">
            <span>Subtotal de productos</span><strong>{currency.format(subtotal)}</strong>
            <span>Envío</span><strong>{currency.format(deliveryMode === 'HOME' ? Number(shippingCop) || 0 : 0)}</strong>
            <span>Total estimado</span><strong>{currency.format(subtotal + (deliveryMode === 'HOME' ? Number(shippingCop) || 0 : 0))}</strong>
          </div>
        </section>

        <footer className="order-form-actions">
          <Button type="button" variant="quiet" disabled={saving} onClick={onClose}>Cancelar</Button>
          <Button type="submit" disabled={saving}>{saving ? 'Guardando…' : 'Crear pedido'}</Button>
        </footer>
      </form>
    </section>
  );
}
