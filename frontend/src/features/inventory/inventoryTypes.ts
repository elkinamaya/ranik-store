export type InventoryMovementType = 'RECEIPT' | 'ADJUSTMENT_IN' | 'ADJUSTMENT_OUT' | 'DAMAGE_OUT';

export interface InventoryItem {
  variantId: string;
  sku: string;
  productId: string;
  productName: string;
  quantityOnHand: number;
  quantityReserved: number;
  quantityAvailable: number;
  minimumStock: number;
  variantActive: boolean;
  updatedAt: string;
}

export interface InventoryPage {
  content: InventoryItem[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export interface InventoryMovement {
  id: string;
  variantId: string;
  type: InventoryMovementType;
  quantity: number;
  occurredAt: string;
  reason: string;
  notes: string | null;
  referenceType: string | null;
  referenceId: string | null;
  balanceAfter: number;
  createdAt: string;
}

export interface InventoryMovementsPage {
  content: InventoryMovement[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export interface InventoryListQuery {
  search?: string;
  page: number;
  size: number;
  sort: 'sku' | 'quantityOnHand' | 'updatedAt';
  direction: 'asc' | 'desc';
}

export interface InventoryMovementListQuery {
  page: number;
  size: number;
}

export interface InventoryMovementInput {
  type: InventoryMovementType;
  quantity: number;
  reason: string;
  notes?: string;
}
