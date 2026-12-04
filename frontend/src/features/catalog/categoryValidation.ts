export interface CategoryValidationErrors {
  name?: string;
  description?: string;
}

export function validateCategoryFields(name: string, description: string): CategoryValidationErrors {
  const errors: CategoryValidationErrors = {};
  const trimmedName = name.trim();
  const trimmedDescription = description.trim();

  if (!trimmedName) errors.name = 'Escribe el nombre del Tipo de Café.';
  else if (trimmedName.length > 100) errors.name = 'El nombre admite máximo 100 caracteres.';
  if (trimmedDescription.length > 500) errors.description = 'La descripción admite máximo 500 caracteres.';

  return errors;
}
