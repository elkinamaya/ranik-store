import type { ProductBaseInput } from './productTypes';

export type ProductFieldErrors = Partial<Record<keyof ProductBaseInput, string>>;

const MAX_LENGTHS: Partial<Record<keyof ProductBaseInput, number>> = {
  name: 160,
  description: 2000,
  origin: 160,
  region: 160,
  variety: 160,
  process: 160,
  flavorNotes: 1000,
  roastProfile: 500,
};

export function validateProductFields(
  product: ProductBaseInput,
  activeCategoryIds: ReadonlySet<string>,
): ProductFieldErrors {
  const errors: ProductFieldErrors = {};
  const name = product.name.trim();

  if (!name) errors.name = 'Escribe el nombre del producto.';
  else if (name.length > 160) errors.name = 'El nombre admite máximo 160 caracteres.';

  if (!product.categoryId) errors.categoryId = 'Selecciona un Tipo de Café.';
  else if (!activeCategoryIds.has(product.categoryId)) {
    errors.categoryId = 'Selecciona un Tipo de Café activo para guardar el producto.';
  }

  for (const [field, maxLength] of Object.entries(MAX_LENGTHS) as [keyof ProductBaseInput, number][]) {
    const value = product[field];
    if (typeof value === 'string' && value.length > maxLength) {
      errors[field] = `Este campo admite máximo ${maxLength} caracteres.`;
    }
  }
  return errors;
}
