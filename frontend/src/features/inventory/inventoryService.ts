import { apiRequest } from '../../api/client';
import type {
  InventoryItem,
  InventoryListQuery,
  InventoryMovement,
  InventoryMovementInput,
  InventoryMovementListQuery,
  InventoryMovementsPage,
  InventoryPage,
} from './inventoryTypes';

const INVENTORY_PATH = '/api/inventory';

export const inventoryService = {
  list(query: InventoryListQuery): Promise<InventoryPage> {
    const parameters = new URLSearchParams({
      page: String(query.page),
      size: String(query.size),
      sort: query.sort,
      direction: query.direction,
    });
    if (query.search) parameters.set('search', query.search);
    return apiRequest<InventoryPage>(`${INVENTORY_PATH}?${parameters.toString()}`);
  },

  get(variantId: string): Promise<InventoryItem> {
    return apiRequest<InventoryItem>(`${INVENTORY_PATH}/variants/${encodeURIComponent(variantId)}`);
  },

  movements(variantId: string, query: InventoryMovementListQuery): Promise<InventoryMovementsPage> {
    const parameters = new URLSearchParams({
      page: String(query.page),
      size: String(query.size),
      sort: 'occurredAt',
      direction: 'desc',
    });
    return apiRequest<InventoryMovementsPage>(
      `${INVENTORY_PATH}/variants/${encodeURIComponent(variantId)}/movements?${parameters.toString()}`,
    );
  },

  recordMovement(variantId: string, movement: InventoryMovementInput): Promise<InventoryMovement> {
    return apiRequest<InventoryMovement>(
      `${INVENTORY_PATH}/variants/${encodeURIComponent(variantId)}/movements`,
      'POST',
      movement,
    );
  },
};
