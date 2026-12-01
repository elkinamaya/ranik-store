import type { GrindMode, ProductVariantInput } from './variantTypes';

export type VariantFieldErrors = Partial<Record<keyof ProductVariantInput, string>>;

export function validateVariantFields(value: {
  sku: string;
  presentationGrams: string;
  grindMode: string;
  priceCop: string;
  minimumStock: string;
}): { errors: VariantFieldErrors; normalized?: ProductVariantInput } {
  const errors: VariantFieldErrors = {};
  const sku = value.sku.trim();
  const grams = Number(value.presentationGrams);
  const price = Number(value.priceCop);
  const minimumStock = Number(value.minimumStock);

  if (!sku) errors.sku = 'El SKU es obligatorio.';
  else if (sku.length > 40) errors.sku = 'El SKU admite máximo 40 caracteres.';
  if (!value.presentationGrams.trim() || !Number.isInteger(grams) || grams <= 0 || grams > 2_147_483_647) {
    errors.presentationGrams = 'El peso debe ser un número entero mayor que cero.';
  }
  if (value.grindMode !== 'GROUND' && value.grindMode !== 'WHOLE_BEAN') {
    errors.grindMode = 'Selecciona un tipo de molienda válido.';
  }
  if (!value.priceCop.trim() || !Number.isSafeInteger(price) || price < 0) {
    errors.priceCop = 'El precio debe ser un entero no negativo que pueda representarse sin pérdida de precisión.';
  }
  if (!/^[0-9]+$/.test(value.minimumStock)
      || !Number.isSafeInteger(minimumStock)
      || minimumStock < 0
      || minimumStock > 2_147_483_647) {
    errors.minimumStock = 'El stock mínimo debe ser un entero no negativo.';
  }

  if (Object.keys(errors).length) return { errors };
  return {
    errors,
    normalized: {
      sku,
      presentationGrams: grams,
      grindMode: value.grindMode as GrindMode,
      priceCop: price,
      minimumStock,
    },
  };
}
