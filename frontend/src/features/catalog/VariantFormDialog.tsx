import { useState, type FormEvent } from 'react';
import { ApiError } from '../../api/ApiError';
import { Button } from '../../components/ui/Button';
import { Dialog } from '../../components/ui/Dialog';
import { ErrorState } from '../../components/ui/Feedback';
import { Input } from '../../components/ui/Input';
import { Select } from '../../components/ui/Select';
import type { GrindMode, ProductVariant, ProductVariantInput } from './variantTypes';
import { validateVariantFields } from './variantValidation';

interface VariantFormDialogProps {
  variant?: ProductVariant;
  saving: boolean;
  onClose: () => void;
  onSave: (value: ProductVariantInput) => Promise<void>;
}

export function VariantFormDialog({ variant, saving, onClose, onSave }: VariantFormDialogProps) {
  const [sku, setSku] = useState(variant?.sku ?? '');
  const [presentationGrams, setPresentationGrams] = useState(String(variant?.presentationGrams ?? ''));
  const [grindMode, setGrindMode] = useState(variant?.grindMode ?? 'GROUND');
  const [priceCop, setPriceCop] = useState(variant ? String(variant.priceCop) : '');
  const [minimumStock, setMinimumStock] = useState(variant ? String(variant.minimumStock) : '');
  const [errors, setErrors] = useState<Partial<Record<keyof ProductVariantInput | 'form', string>>>({});

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const result = validateVariantFields({ sku, presentationGrams, grindMode, priceCop, minimumStock });
    setErrors(result.errors);
    if (!result.normalized) return;

    try {
      await onSave(result.normalized);
    } catch (error) {
      if (error instanceof ApiError && error.status === 400 && Object.keys(error.details).length) {
        setErrors({ ...error.details, form: error.message });
      } else {
        setErrors({ form: error instanceof Error ? error.message : 'No fue posible guardar la variante.' });
      }
    }
  }

  return (
    <Dialog size="regular" title={variant ? 'Editar variante' : 'Nueva variante'}
      description="Define la presentación comercial de este producto." onClose={saving ? () => undefined : onClose}>
      <form className="variant-form" onSubmit={(event) => void submit(event)} noValidate>
        {errors.form && <ErrorState title={errors.form} />}
        <Input label="SKU" name="variant-sku" autoFocus required maxLength={40} value={sku}
          hint="Código único de la variante para identificarla. Ej.: HUI-250-MOL (Huila, 250 g, molido)."
          error={errors.sku}
          onChange={(event) => setSku(event.target.value)} />
        <div className="variant-form-grid">
          <Input label="Peso de presentación (g)" name="variant-weight" type="number" min={1} step={1} required
            value={presentationGrams} error={errors.presentationGrams}
            onChange={(event) => setPresentationGrams(event.target.value)} />
          <Select label="Molienda" name="variant-grind" value={grindMode}
            options={[{ value: 'GROUND', label: 'Molido' }, { value: 'WHOLE_BEAN', label: 'En grano' }]}
            error={errors.grindMode} onChange={(event) => setGrindMode(event.target.value as GrindMode)} />
          <Input label="Precio (COP)" name="variant-price" type="number" min={0} step={1} required
            value={priceCop} error={errors.priceCop} onChange={(event) => setPriceCop(event.target.value)} />
          <Input label="Stock mínimo" name="variant-minimum-stock" type="text" inputMode="numeric"
            pattern="[0-9]*" maxLength={10} required
            value={minimumStock} error={errors.minimumStock}
            hint="Umbral de reposición; no define las existencias iniciales."
            onChange={(event) => {
              if (/^\d*$/.test(event.target.value)) setMinimumStock(event.target.value);
            }} />
        </div>
        <p className="variant-inventory-note">
          El inventario de cada variante inicia en cero. Registra entradas y ajustes desde la sección Inventario.
        </p>
        <footer className="dialog-actions">
          <Button type="button" variant="quiet" disabled={saving} onClick={onClose}>Cancelar</Button>
          <Button type="submit" disabled={saving}>{saving ? 'Guardando…' : variant ? 'Guardar cambios' : 'Crear variante'}</Button>
        </footer>
      </form>
    </Dialog>
  );
}
