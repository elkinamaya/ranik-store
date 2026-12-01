import { useState, type FormEvent } from 'react';
import { ApiError } from '../../api/ApiError';
import { Button } from '../../components/ui/Button';
import { Dialog } from '../../components/ui/Dialog';
import { ErrorState } from '../../components/ui/Feedback';
import { Input } from '../../components/ui/Input';
import { Select } from '../../components/ui/Select';
import type { InventoryMovementInput, InventoryMovementType } from './inventoryTypes';
import { validateInventoryMovement, type InventoryMovementErrors } from './inventoryValidation';

interface InventoryMovementFormDialogProps {
  sku: string;
  quantityOnHand: number;
  onClose: () => void;
  onSave: (movement: InventoryMovementInput) => Promise<void>;
}

const movementOptions = [
  { value: 'RECEIPT', label: 'Entrada de mercancía' },
  { value: 'ADJUSTMENT_IN', label: 'Ajuste positivo' },
  { value: 'ADJUSTMENT_OUT', label: 'Ajuste negativo' },
  { value: 'DAMAGE_OUT', label: 'Salida por daño' },
];

const movementLabels: Record<InventoryMovementType, string> = {
  RECEIPT: 'Entrada de mercancía',
  ADJUSTMENT_IN: 'Ajuste positivo',
  ADJUSTMENT_OUT: 'Ajuste negativo',
  DAMAGE_OUT: 'Salida por daño',
};

export function InventoryMovementFormDialog({
  sku,
  quantityOnHand,
  onClose,
  onSave,
}: InventoryMovementFormDialogProps) {
  const [type, setType] = useState<InventoryMovementType>('RECEIPT');
  const [quantity, setQuantity] = useState('');
  const [reason, setReason] = useState('');
  const [notes, setNotes] = useState('');
  const [errors, setErrors] = useState<InventoryMovementErrors>({});
  const [confirmation, setConfirmation] = useState<InventoryMovementInput>();
  const [saving, setSaving] = useState(false);

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const result = validateInventoryMovement({ type, quantity, reason, notes }, quantityOnHand);
    setErrors(result.errors);
    if (!result.value) return;

    if (type === 'ADJUSTMENT_OUT' || type === 'DAMAGE_OUT') {
      setConfirmation(result.value);
      return;
    }
    void save(result.value);
  }

  async function save(movement: InventoryMovementInput) {
    setSaving(true);
    setErrors({});
    try {
      await onSave(movement);
      onClose();
    } catch (error) {
      if (error instanceof ApiError && error.status === 400 && Object.keys(error.details).length > 0) {
        setErrors({ ...error.details, form: error.message });
      } else {
        setErrors({ form: error instanceof Error ? error.message : 'No fue posible registrar el movimiento.' });
      }
      setConfirmation(undefined);
    } finally {
      setSaving(false);
    }
  }

  const destructive = confirmation !== undefined;
  return (
    <Dialog
      size="regular"
      title={destructive ? 'Confirmar salida de existencias' : 'Registrar movimiento'}
      description={destructive
        ? `Confirma el movimiento de ${confirmation.quantity} unidad(es) para ${sku}.`
        : `Registra un movimiento para la variante ${sku}.`}
      onClose={saving ? () => undefined : onClose}
    >
      {destructive ? (
        <div className="confirm-dialog-content">
          <p>
            Vas a registrar <strong>{movementLabels[confirmation.type].toLowerCase()}</strong> por{' '}
            <strong>{confirmation.quantity}</strong> unidad(es). El saldo físico actual es {quantityOnHand}.
            Esta acción quedará en el historial.
          </p>
          {errors.form && <ErrorState title={errors.form} />}
          <div className="dialog-actions">
            <Button type="button" variant="quiet" disabled={saving} onClick={() => setConfirmation(undefined)}>
              Volver
            </Button>
            <Button type="button" variant="danger" disabled={saving} onClick={() => void save(confirmation)}>
              {saving ? 'Registrando…' : 'Confirmar movimiento'}
            </Button>
          </div>
        </div>
      ) : (
        <form className="inventory-movement-form" onSubmit={(event) => void submit(event)} noValidate>
          {errors.form && <ErrorState title={errors.form} />}
          <Select
            label="Tipo de movimiento"
            name="inventory-movement-type"
            value={type}
            options={movementOptions}
            onChange={(event) => setType(event.target.value as InventoryMovementType)}
          />
          <Input
            label="Cantidad de unidades"
            name="inventory-movement-quantity"
            type="number"
            min={1}
            step={1}
            required
            value={quantity}
            error={errors.quantity}
            onChange={(event) => setQuantity(event.target.value)}
          />
          <Input
            label="Motivo"
            name="inventory-movement-reason"
            required
            maxLength={1000}
            value={reason}
            error={errors.reason}
            onChange={(event) => setReason(event.target.value)}
          />
          <label className="field">
            <span className="field-label">Notas (opcional)</span>
            <textarea
              className={`textarea${errors.notes ? ' input-error' : ''}`}
              name="inventory-movement-notes"
              maxLength={2000}
              value={notes}
              aria-invalid={Boolean(errors.notes)}
              onChange={(event) => setNotes(event.target.value)}
            />
            {errors.notes && <span className="field-error">{errors.notes}</span>}
          </label>
          {(type === 'ADJUSTMENT_OUT' || type === 'DAMAGE_OUT') && (
            <p className="inventory-form-note">Se pedirá confirmación antes de registrar esta salida.</p>
          )}
          <footer className="dialog-actions">
            <Button type="button" variant="quiet" disabled={saving} onClick={onClose}>Cancelar</Button>
            <Button type="submit" disabled={saving}>{saving ? 'Validando…' : 'Continuar'}</Button>
          </footer>
        </form>
      )}
    </Dialog>
  );
}
