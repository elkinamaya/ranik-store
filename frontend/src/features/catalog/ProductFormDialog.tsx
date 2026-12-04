import { useMemo, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { ApiError } from '../../api/ApiError';
import { Button } from '../../components/ui/Button';
import { Dialog } from '../../components/ui/Dialog';
import { ErrorState } from '../../components/ui/Feedback';
import { Input } from '../../components/ui/Input';
import { Select } from '../../components/ui/Select';
import type { Category } from './categoryTypes';
import type { ProductBase, ProductBaseInput } from './productTypes';
import { validateProductFields } from './productValidation';

interface ProductFormDialogProps {
  product?: ProductBase;
  categories: Category[];
  saving: boolean;
  onClose: () => void;
  onSave: (product: ProductBaseInput) => Promise<void>;
}

function toInput(product?: ProductBase): ProductBaseInput {
  return {
    categoryId: product?.categoryId ?? '',
    name: product?.name ?? '',
    description: product?.description ?? '',
    origin: product?.origin ?? '',
    region: product?.region ?? '',
    variety: product?.variety ?? '',
    process: product?.process ?? '',
    flavorNotes: product?.flavorNotes ?? '',
    roastProfile: product?.roastProfile ?? '',
  };
}

export function ProductFormDialog({ product, categories, saving, onClose, onSave }: ProductFormDialogProps) {
  const [values, setValues] = useState<ProductBaseInput>(() => toInput(product));
  const [errors, setErrors] = useState<Partial<Record<keyof ProductBaseInput | 'form', string>>>({});
  const [step, setStep] = useState(1);
  const editing = Boolean(product);
  const activeCategories = useMemo(() => categories.filter((category) => category.active), [categories]);
  const activeCategoryIds = useMemo(() => new Set(activeCategories.map((category) => category.id)), [activeCategories]);
  const inactiveCurrentCategory = product && !activeCategoryIds.has(product.categoryId)
    ? categories.find((category) => category.id === product.categoryId)
    : undefined;
  const categoryOptions = [
    ...activeCategories.map((category) => ({ value: category.id, label: category.name })),
    ...(inactiveCurrentCategory
      ? [{ value: inactiveCurrentCategory.id, label: `${inactiveCurrentCategory.name} (inactiva)`, disabled: true }]
      : product && !activeCategoryIds.has(product.categoryId)
        ? [{ value: product.categoryId, label: 'Tipo de Café inactivo (no disponible)', disabled: true }]
        : []),
  ];

  function setField<K extends keyof ProductBaseInput>(field: K, value: ProductBaseInput[K]) {
    setValues((previous) => ({ ...previous, [field]: value }));
    setErrors((previous) => ({ ...previous, [field]: undefined, form: undefined }));
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const normalized: ProductBaseInput = {
      categoryId: values.categoryId,
      name: values.name.trim(),
      description: values.description?.trim() || null,
      origin: values.origin?.trim() || null,
      region: values.region?.trim() || null,
      variety: values.variety?.trim() || null,
      process: values.process?.trim() || null,
      flavorNotes: values.flavorNotes?.trim() || null,
      roastProfile: values.roastProfile?.trim() || null,
    };
    if (!editing && step < 3) {
      const validation = validateProductFields(normalized, activeCategoryIds);
      if (step === 1) {
        if (!normalized.categoryId) {
          setErrors({ categoryId: 'Selecciona un Tipo de Café activo.' });
          return;
        }
        setErrors({});
        setStep(2);
        return;
      }
      const productValidation = {
        name: validation.name,
        description: validation.description,
      };
      if (productValidation.name || productValidation.description) {
        setErrors(productValidation);
        return;
      }
      setErrors({});
      setStep(3);
      return;
    }
    const validation = validateProductFields(normalized, activeCategoryIds);
    setErrors(validation);
    if (Object.keys(validation).length > 0) return;

    try {
      await onSave(normalized);
    } catch (error) {
      if (error instanceof ApiError && error.status === 400 && Object.keys(error.details).length > 0) {
        setErrors({
          name: error.details.name,
          categoryId: error.details.categoryId,
          description: error.details.description,
          origin: error.details.origin,
          region: error.details.region,
          variety: error.details.variety,
          process: error.details.process,
          flavorNotes: error.details.flavorNotes,
          roastProfile: error.details.roastProfile,
          form: error.message,
        });
        return;
      }
      setErrors({ form: error instanceof Error ? error.message : 'No fue posible guardar el producto.' });
    }
  }

  return (
    <Dialog
      size="wide"
      title={editing ? 'Editar producto' : 'Nuevo producto'}
      description={editing ? 'Actualiza la información del café.' : 'Registra un producto base de tu catálogo.'}
      onClose={saving ? () => undefined : onClose}
    >
      <form className="product-form" onSubmit={(event) => void submit(event)} noValidate>
        {errors.form && <ErrorState title={errors.form} className="product-form-error" />}
        {!editing && (
          <ol className="product-create-steps" aria-label="Pasos para crear el producto">
            {['Tipo de Café', 'Datos del producto', 'Revisión'].map((label, index) => (
              <li key={label} className={step === index + 1 ? 'is-current' : step > index + 1 ? 'is-complete' : ''}>
                <span>{index + 1}</span>{label}
              </li>
            ))}
          </ol>
        )}

        {(editing || step === 1) && (
          <div className="product-form-grid">
            <Select
              label="Tipo de Café"
              name="product-category"
              options={categoryOptions}
              placeholder={activeCategories.length ? 'Selecciona un tipo de café' : 'No hay tipos activos'}
              value={values.categoryId}
              required
              error={errors.categoryId}
              onChange={(event) => setField('categoryId', event.target.value)}
            />
          </div>
        )}

        {(editing || step === 2) && (
          <>
            {editing && (
              <Select
                label="Tipo de Café"
                name="product-category"
                options={categoryOptions}
                placeholder={activeCategories.length ? 'Selecciona un tipo de café' : 'No hay tipos activos'}
                value={values.categoryId}
                required
                error={errors.categoryId}
                onChange={(event) => setField('categoryId', event.target.value)}
              />
            )}
            <div className="product-form-grid">
              <Input label="Nombre comercial" name="product-name" autoFocus required maxLength={160}
                value={values.name} placeholder="Ej. Café Huila" error={errors.name}
                onChange={(event) => setField('name', event.target.value)} />
              <div className="field product-field-wide">
                <label className="field-label" htmlFor="product-description">Descripción comercial <span>(opcional)</span></label>
                <textarea id="product-description" className={`textarea ${errors.description ? 'input-error' : ''}`}
                  rows={3} maxLength={2000} value={values.description ?? ''}
                  onChange={(event) => setField('description', event.target.value)}
                  aria-invalid={Boolean(errors.description)} />
              </div>
            </div>
            <div className="product-form-section">
              <div className="product-form-section-heading">
                <h3>Información del café</h3>
                <p>Datos descriptivos del producto base; no representan presentaciones ni inventario.</p>
              </div>
              <div className="product-form-grid">
                <Input label="Origen" name="product-origin" maxLength={160} value={values.origin ?? ''}
                  error={errors.origin} placeholder="Ej. Colombia" onChange={(event) => setField('origin', event.target.value)} />
                <Input label="Región" name="product-region" maxLength={160} value={values.region ?? ''}
                  error={errors.region} placeholder="Ej. Huila" onChange={(event) => setField('region', event.target.value)} />
                <Input label="Variedad" name="product-variety" maxLength={160} value={values.variety ?? ''}
                  error={errors.variety} placeholder="Ej. Caturra" onChange={(event) => setField('variety', event.target.value)} />
                <Input label="Proceso" name="product-process" maxLength={160} value={values.process ?? ''}
                  error={errors.process} placeholder="Ej. Lavado" onChange={(event) => setField('process', event.target.value)} />
                <div className="field">
                  <label className="field-label" htmlFor="product-flavor-notes">Notas de sabor <span>(opcional)</span></label>
                  <textarea id="product-flavor-notes" className="textarea" rows={2} maxLength={1000}
                    value={values.flavorNotes ?? ''} onChange={(event) => setField('flavorNotes', event.target.value)} />
                </div>
                <div className="field">
                  <label className="field-label" htmlFor="product-roast-profile">Perfil de tueste <span>(opcional)</span></label>
                  <textarea id="product-roast-profile" className="textarea" rows={2} maxLength={500}
                    value={values.roastProfile ?? ''} onChange={(event) => setField('roastProfile', event.target.value)} />
                </div>
              </div>
            </div>
          </>
        )}

        {!editing && step === 3 && (
          <div className="product-review">
            <h3>Revisa la información antes de guardar</h3>
            <dl>
              <div><dt>Tipo de Café</dt><dd>{categoryOptions.find((option) => option.value === values.categoryId)?.label ?? '—'}</dd></div>
              <div><dt>Nombre</dt><dd>{values.name}</dd></div>
              <div className="product-field-wide"><dt>Descripción</dt><dd>{values.description?.trim() || '—'}</dd></div>
              <div><dt>Origen</dt><dd>{values.origin?.trim() || '—'}</dd></div>
              <div><dt>Región</dt><dd>{values.region?.trim() || '—'}</dd></div>
              <div><dt>Variedad</dt><dd>{values.variety?.trim() || '—'}</dd></div>
              <div><dt>Proceso</dt><dd>{values.process?.trim() || '—'}</dd></div>
            </dl>
            <p>Después de crear el producto podrás gestionar sus variantes comerciales desde su detalle.</p>
          </div>
        )}

        {inactiveCurrentCategory && (
          <p className="inactive-category-notice" role="note">
            El Tipo de Café actual está inactivo. El backend exige uno activo para guardar cambios; selecciona uno activo.
          </p>
        )}

        <footer className="dialog-actions">
          {product && <Link className="button button-secondary variant-dialog-link" to={`/catalog/products/${encodeURIComponent(product.id)}/variants`}>Administrar variantes</Link>}
          {!editing && step > 1 && (
            <Button type="button" variant="quiet" disabled={saving} onClick={() => setStep((current) => current - 1)}>Anterior</Button>
          )}
          <Button type="button" variant="quiet" disabled={saving} onClick={onClose}>Cancelar</Button>
          <Button type="submit" disabled={saving || activeCategories.length === 0}>
            {saving ? 'Guardando…' : editing ? 'Guardar cambios'
              : step === 1 ? 'Continuar'
                : step === 2 ? 'Revisar producto'
                  : 'Crear producto'}
          </Button>
        </footer>
      </form>
    </Dialog>
  );
}
