import { apiRequest } from '../../api/client';
import type {
  OrderDetail,
  OrderInput,
  OrderListQuery,
  OrderSummary,
  Page,
  PaymentInput,
  PaymentRecord,
  Shipment,
  VariantOption,
} from './orderTypes';

const ORDER_PATH = '/api/orders';
const SHIPMENT_PATH = '/api/shipments';
const PAYMENT_PATH = '/api/payments';

export const orderService = {
  list(query: OrderListQuery): Promise<Page<OrderSummary>> {
    const parameters = new URLSearchParams({
      page: String(query.page),
      size: String(query.size),
      sort: 'placedAt',
      direction: 'desc',
    });
    if (query.search) parameters.set('search', query.search);
    if (query.status) parameters.set('status', query.status);
    return apiRequest<Page<OrderSummary>>(`${ORDER_PATH}?${parameters.toString()}`);
  },

  variants(search: string, page = 0): Promise<Page<VariantOption>> {
    const parameters = new URLSearchParams({
      page: String(page),
      size: '20',
      sort: 'sku',
      direction: 'asc',
    });
    if (search.trim()) parameters.set('search', search.trim());
    return apiRequest<Page<VariantOption>>(`${ORDER_PATH}/variants?${parameters.toString()}`);
  },

  get(id: string): Promise<OrderDetail> {
    return apiRequest<OrderDetail>(`${ORDER_PATH}/${encodeURIComponent(id)}`);
  },

  payments(orderId: string, page = 0): Promise<Page<PaymentRecord>> {
    const parameters = new URLSearchParams({
      page: String(page),
      size: '20',
      sort: 'receivedAt',
      direction: 'desc',
    });
    return apiRequest<Page<PaymentRecord>>(
      `${ORDER_PATH}/${encodeURIComponent(orderId)}/payments?${parameters.toString()}`,
    );
  },

  registerPayment(orderId: string, input: PaymentInput): Promise<PaymentRecord> {
    return apiRequest<PaymentRecord>(
      `${ORDER_PATH}/${encodeURIComponent(orderId)}/payments`,
      'POST',
      input,
    );
  },

  getPayment(paymentId: string): Promise<PaymentRecord> {
    return apiRequest<PaymentRecord>(`${PAYMENT_PATH}/${encodeURIComponent(paymentId)}`);
  },

  voidPayment(paymentId: string, reason: string): Promise<PaymentRecord> {
    return apiRequest<PaymentRecord>(
      `${PAYMENT_PATH}/${encodeURIComponent(paymentId)}/void`,
      'POST',
      { reason },
    );
  },

  create(input: OrderInput): Promise<OrderDetail> {
    return apiRequest<OrderDetail>(ORDER_PATH, 'POST', input);
  },

  update(id: string, input: OrderInput): Promise<OrderDetail> {
    return apiRequest<OrderDetail>(`${ORDER_PATH}/${encodeURIComponent(id)}`, 'PUT', input);
  },

  confirm(id: string): Promise<OrderDetail> {
    return apiRequest<OrderDetail>(`${ORDER_PATH}/${encodeURIComponent(id)}/confirm`, 'POST');
  },

  cancel(id: string, reason: string): Promise<OrderDetail> {
    return apiRequest<OrderDetail>(`${ORDER_PATH}/${encodeURIComponent(id)}/cancel`, 'POST', { reason });
  },

  startPreparation(id: string): Promise<OrderDetail> {
    return apiRequest<OrderDetail>(`${ORDER_PATH}/${encodeURIComponent(id)}/preparation`, 'POST');
  },

  readyForShipment(id: string): Promise<OrderDetail> {
    return apiRequest<OrderDetail>(`${ORDER_PATH}/${encodeURIComponent(id)}/ready-for-shipment`, 'POST');
  },

  readyForPickup(shipmentId: string): Promise<Shipment> {
    return apiRequest<Shipment>(
      `${SHIPMENT_PATH}/${encodeURIComponent(shipmentId)}/ready-for-pickup`,
      'POST',
    );
  },

  dispatch(shipmentId: string, carrierName: string, trackingNumber: string): Promise<Shipment> {
    return apiRequest<Shipment>(`${SHIPMENT_PATH}/${encodeURIComponent(shipmentId)}/dispatch`, 'POST', {
      carrierName: carrierName || null,
      trackingNumber: trackingNumber || null,
      notes: null,
    });
  },

  deliver(shipmentId: string): Promise<Shipment> {
    return apiRequest<Shipment>(`${SHIPMENT_PATH}/${encodeURIComponent(shipmentId)}/deliver`, 'POST');
  },

  pickUp(shipmentId: string, pickedUpBy: string): Promise<Shipment> {
    return apiRequest<Shipment>(`${SHIPMENT_PATH}/${encodeURIComponent(shipmentId)}/pickup`, 'POST', {
      pickedUpBy,
    });
  },

  reportIncident(shipmentId: string, reason: string): Promise<Shipment> {
    return apiRequest<Shipment>(`${SHIPMENT_PATH}/${encodeURIComponent(shipmentId)}/incident`, 'POST', {
      reason,
    });
  },

  resumeAfterIncident(shipmentId: string): Promise<Shipment> {
    return apiRequest<Shipment>(`${SHIPMENT_PATH}/${encodeURIComponent(shipmentId)}/resume`, 'POST');
  },
};
