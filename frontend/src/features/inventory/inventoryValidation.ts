import type { InventoryMovementInput, InventoryMovementType } from './inventoryTypes';

export interface InventoryMovementFields {
  type: InventoryMovementType;
  quantity: string;
  reason: string;
  notes: string;
}

export type InventoryMovementErrors = Partial<Record<keyof InventoryMovementFields | 'form', string>>;

export function validateInventoryMovement(
  fields: InventoryMovementFields,
  quantityOnHand: number,
): { value?: InventoryMovementInput; errors: InventoryMovementErrors } {
  const errors: InventoryMovementErrors = {};
  const quantity = Number(fields.quantity);
  if (!/^[0-9]+$/.test(fields.quantity) || !Number.isSafeInteger(quantity) || quantity <= 0 || quantity > 2147483647) {
    errors.quantity = 'Ingresa una cantidad entera mayor que cero.';
  }

  const reason = fields.reason.trim();
  if (!reason) errors.reason = 'El motivo es obligatorio.';
  else if (reason.length > 1000) errors.reason = 'El motivo no puede superar 1000 caracteres.';

  const notes = fields.notes.trim();
  if (notes.length > 2000) errors.notes = 'Las notas no pueden superar 2000 caracteres.';

  if (!errors.quantity && (fields.type === 'ADJUSTMENT_OUT' || fields.type === 'DAMAGE_OUT')
      && quantity > quantityOnHand) {
    errors.quantity = 'La cantidad supera las existencias físicas actuales.';
  }

  if (Object.keys(errors).length > 0) return { errors };
  return {
    value: {
      type: fields.type,
      quantity,
      reason,
      ...(notes ? { notes } : {}),
    },
    errors,
  };
}
