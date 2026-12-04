import { useState, type FormEvent } from 'react';
import { ApiError } from '../../api/ApiError';
import { Button } from '../../components/ui/Button';
import { Dialog } from '../../components/ui/Dialog';
import { Input } from '../../components/ui/Input';
import { ErrorState } from '../../components/ui/Feedback';
import type { Category, CategoryInput } from './categoryTypes';
import { validateCategoryFields } from './categoryValidation';

interface CategoryFormDialogProps {
  category?: Category;
  saving: boolean;
  onClose: () => void;
  onSave: (value: CategoryInput) => Promise<void>;
}

export function CategoryFormDialog({ category, saving, onClose, onSave }: CategoryFormDialogProps) {
  const [name, setName] = useState(category?.name ?? '');
  const [description, setDescription] = useState(category?.description ?? '');
  const [errors, setErrors] = useState<{ name?: string; description?: string; form?: string }>({});
  const editing = Boolean(category);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const normalizedName = name.trim();
    const normalizedDescription = description.trim();
    const nextErrors = validateCategoryFields(name, description);
    setErrors(nextErrors);
    if (Object.keys(nextErrors).length > 0) return;

    try {
      await onSave({ name: normalizedName, description: normalizedDescription || null });
    } catch (error) {
      if (error instanceof ApiError && error.status === 400 && Object.keys(error.details).length > 0) {
        setErrors({
          name: error.details.name,
          description: error.details.description,
          form: error.message,
        });
        return;
      }
      setErrors({ form: error instanceof Error ? error.message : 'No fue posible guardar el Tipo de Café.' });
    }
  }

  return (
    <Dialog
      title={editing ? 'Editar Tipo de Café' : 'Nuevo Tipo de Café'}
      description={editing ? 'Actualiza la información de este tipo de café.' : 'Crea un tipo para organizar tus cafés.'}
      onClose={saving ? () => undefined : onClose}
    >
      <form className="category-form" onSubmit={(event) => void submit(event)} noValidate>
        {errors.form && <ErrorState title={errors.form} />}
        <Input
          label="Nombre"
          name="category-name"
          autoFocus
          maxLength={100}
          required
          value={name}
          placeholder="Ej. Café de origen"
          error={errors.name}
          onChange={(event) => {
            setName(event.target.value);
            setErrors((previous) => ({ ...previous, name: undefined, form: undefined }));
          }}
        />
        <div className="field">
          <label className="field-label" htmlFor="category-description">Descripción <span>(opcional)</span></label>
          <textarea
            id="category-description"
            name="category-description"
            className={`textarea ${errors.description ? 'input-error' : ''}`}
            maxLength={500}
            rows={4}
            value={description}
            placeholder="Añade un detalle breve si lo necesitas"
            aria-invalid={Boolean(errors.description)}
            aria-describedby={errors.description ? 'category-description-error' : undefined}
            onChange={(event) => {
              setDescription(event.target.value);
              setErrors((previous) => ({ ...previous, description: undefined, form: undefined }));
            }}
          />
          {errors.description && <span id="category-description-error" className="field-error">{errors.description}</span>}
          <span className="field-counter">{description.length}/500</span>
        </div>
        <footer className="dialog-actions">
          <Button type="button" variant="quiet" disabled={saving} onClick={onClose}>Cancelar</Button>
          <Button type="submit" disabled={saving}>
            {saving ? 'Guardando…' : editing ? 'Guardar cambios' : 'Crear Tipo de Café'}
          </Button>
        </footer>
      </form>
    </Dialog>
  );
}
