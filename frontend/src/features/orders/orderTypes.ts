export type OrderStatus =
  | 'RECIBIDO'
  | 'CONFIRMADO'
  | 'EN_PREPARACION'
  | 'LISTO_PARA_ENVIO'
  | 'ENVIADO'
  | 'ENTREGADO'
  | 'LISTO_PARA_RECOGIDA'
  | 'CANCELADO';

export type DeliveryMode = 'HOME' | 'PICKUP';
export type OrderChannel = 'WHATSAPP' | 'PRESENCIAL';
export type OrderPaymentStatus = 'SIN_PAGO' | 'PARCIAL' | 'PAGADO';
export type PaymentMethod = 'CASH' | 'TRANSFER' | 'NEQUI' | 'OTHER';
export type PaymentRecordStatus = 'RECEIVED' | 'VOIDED';
export type ShipmentStatus =
  | 'PENDING'
  | 'IN_TRANSIT'
  | 'DELIVERED'
  | 'INCIDENT'
  | 'READY_FOR_PICKUP'
  | 'PICKED_UP'
  | 'CANCELLED';

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export interface OrderSummary {
  id: string;
  orderNumber: string;
  customerId: string | null;
  buyerNameSnapshot: string;
  buyerPhoneSnapshot: string | null;
  status: OrderStatus;
  channel: OrderChannel;
  deliveryMode: DeliveryMode;
  placedAt: string;
  subtotalCop: number;
  shippingCop: number;
  totalCop: number;
  totalReceivedCop: number;
  balanceDueCop: number;
  paymentStatus: OrderPaymentStatus;
}

export interface OrderItem {
  id: string;
  variantId: string;
  lineNumber: number;
  productNameSnapshot: string;
  skuSnapshot: string;
  presentationGrams: number;
  grindMode: string;
  quantity: number;
  unitPriceCop: number;
  lineTotalCop: number;
  createdAt: string;
  updatedAt: string;
}

export interface OrderStatusHistory {
  id: string;
  fromStatus: OrderStatus | null;
  toStatus: OrderStatus;
  occurredAt: string;
  reason: string | null;
  source: string;
}

export interface Shipment {
  id: string;
  orderId: string;
  status: ShipmentStatus;
  carrierName: string | null;
  trackingNumber: string | null;
  shippedAt: string | null;
  deliveredAt: string | null;
  pickedUpBy: string | null;
  notes: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface OrderDetail extends OrderSummary {
  recipientNameSnapshot: string | null;
  recipientPhoneSnapshot: string | null;
  deliveryAddressSnapshot: string | null;
  deliveryCitySnapshot: string | null;
  deliveryNeighborhoodSnapshot: string | null;
  notes: string | null;
  createdAt: string;
  updatedAt: string;
  items: OrderItem[];
  history: OrderStatusHistory[];
  shipment: Shipment | null;
  payments: PaymentRecord[];
}

export interface PaymentRecord {
  id: string;
  orderId: string;
  method: PaymentMethod;
  methodLabel: string | null;
  amountReceivedCop: number;
  receivedAt: string;
  reference: string | null;
  status: PaymentRecordStatus;
  voidReason: string | null;
  voidedAt: string | null;
  notes: string | null;
  createdAt: string;
  version: number;
}

export interface PaymentInput {
  method: PaymentMethod;
  methodLabel: string | null;
  amountReceivedCop: number;
  reference: string | null;
  notes: string | null;
}

export interface VariantOption {
  variantId: string;
  productName: string;
  sku: string;
  presentationGrams: number;
  grindMode: string;
  priceCop: number;
  quantityOnHand: number;
  quantityReserved: number;
  quantityAvailable: number;
}

export interface OrderInput {
  customerId: string | null;
  buyerName: string | null;
  buyerPhone: string | null;
  channel: OrderChannel;
  deliveryMode: DeliveryMode;
  shippingCop: number;
  recipientName: string | null;
  recipientPhone: string | null;
  deliveryAddress: string | null;
  deliveryCity: string | null;
  deliveryNeighborhood: string | null;
  notes: string | null;
  items: Array<{ variantId: string; quantity: number }>;
}

export interface OrderListQuery {
  search?: string;
  status?: OrderStatus;
  page: number;
  size: number;
}
