export interface CustomerValidationErrors {
  name?: string;
  phone?: string;
  email?: string;
}

export function validateCustomerFields(name: string, phone: string, email: string): CustomerValidationErrors {
  const errors: CustomerValidationErrors = {};
  const trimmedName = name.trim();
  const normalizedPhone = phone.trim().normalize('NFKC');
  const trimmedEmail = email.trim();
  const phoneDigits = normalizedPhone.replace(/\D/g, '');

  if (!trimmedName) errors.name = 'Ingresa el nombre del cliente.';
  else if (Array.from(trimmedName).length > 160) errors.name = 'El nombre admite máximo 160 caracteres.';

  if (!normalizedPhone) errors.phone = 'Ingresa el teléfono de contacto.';
  else if (normalizedPhone.length > 40) errors.phone = 'El teléfono admite máximo 40 caracteres.';
  else if (!/^\+?[0-9][0-9\s().-]*$/.test(normalizedPhone)
    || phoneDigits.length < 7 || phoneDigits.length > 15) {
    errors.phone = 'Usa entre 7 y 15 dígitos en un formato telefónico válido.';
  }

  if (trimmedEmail.length > 254) errors.email = 'El correo admite máximo 254 caracteres.';
  else if (trimmedEmail && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
    errors.email = 'Escribe un correo electrónico válido.';
  }

  return errors;
}
