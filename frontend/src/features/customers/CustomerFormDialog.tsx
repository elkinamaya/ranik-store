import { useState, type FormEvent } from 'react';
import { ApiError } from '../../api/ApiError';
import { Button } from '../../components/ui/Button';
import { Dialog } from '../../components/ui/Dialog';
import { ErrorState } from '../../components/ui/Feedback';
import { Input } from '../../components/ui/Input';
import type { Customer, CustomerInput } from './customerTypes';
import { validateCustomerFields } from './customerValidation';

interface CustomerFormDialogProps {
  customer?: Customer;
  saving: boolean;
  onClose: () => void;
  onSave: (value: CustomerInput) => Promise<void>;
}

export function CustomerFormDialog({ customer, saving, onClose, onSave }: CustomerFormDialogProps) {
  const [name, setName] = useState(customer?.name ?? '');
  const [phone, setPhone] = useState(customer?.phoneDisplay ?? '');
  const [email, setEmail] = useState(customer?.email ?? '');
  const [address, setAddress] = useState(customer?.address ?? '');
  const [city, setCity] = useState(customer?.city ?? '');
  const [neighborhood, setNeighborhood] = useState(customer?.neighborhood ?? '');
  const [errors, setErrors] = useState<{
    name?: string;
    phone?: string;
    email?: string;
    form?: string;
  }>({});
  const editing = Boolean(customer);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const nextErrors = validateCustomerFields(name, phone, email);
    setErrors(nextErrors);
    if (Object.keys(nextErrors).length > 0) return;

    try {
      await onSave({
        name: name.trim(),
        phone: phone.trim(),
        email: email.trim() || null,
        notes: customer?.notes ?? null,
        address: address.trim() || null,
        city: city.trim() || null,
        neighborhood: neighborhood.trim() || null,
      });
    } catch (error) {
      if (error instanceof ApiError && error.status === 400 && Object.keys(error.details).length > 0) {
        setErrors({
          name: error.details.name,
          phone: error.details.phone,
          email: error.details.email,
          form: error.message,
        });
        return;
      }
      setErrors({ form: error instanceof Error ? error.message : 'No fue posible guardar el cliente.' });
    }
  }

  return (
    <Dialog
      title={editing ? 'Editar cliente' : 'Agregar cliente'}
      description={editing ? 'Actualiza los datos de contacto.' : 'Ingresa los datos de nuevo contacto.'}
      onClose={saving ? () => undefined : onClose}
      size="wide"
    >
      <form className="customer-form" onSubmit={(event) => void submit(event)} noValidate>
        {errors.form && <ErrorState title={errors.form} />}
        <div className="customer-form-grid">
          <Input
            label="Nombre"
            name="customer-name"
            autoFocus
            maxLength={160}
            required
            value={name}
            placeholder="Nombre del cliente"
            error={errors.name}
            onChange={(event) => {
              setName(event.target.value);
              setErrors((previous) => ({ ...previous, name: undefined, form: undefined }));
            }}
          />
          <Input
            label="Teléfono / WhatsApp"
            name="customer-phone"
            type="tel"
            maxLength={40}
            required
            value={phone}
            placeholder="+57 300 123 4567"
            hint="Puedes escribirlo con espacios, guiones o paréntesis."
            error={errors.phone}
            onChange={(event) => {
              setPhone(event.target.value);
              setErrors((previous) => ({ ...previous, phone: undefined, form: undefined }));
            }}
          />
          <Input
            label="Correo electrónico"
            name="customer-email"
            type="email"
            maxLength={254}
            value={email}
            placeholder="cliente@ejemplo.com"
            error={errors.email}
            onChange={(event) => {
              setEmail(event.target.value);
              setErrors((previous) => ({ ...previous, email: undefined, form: undefined }));
            }}
          />

          <Input label="Ciudad" name="customer-city" maxLength={160} value={city}
            placeholder="Ej. Medellín" onChange={(event) => setCity(event.target.value)} />
          <Input label="Barrio" name="customer-neighborhood" maxLength={160} value={neighborhood}
            placeholder="Ej. El Poblado" onChange={(event) => setNeighborhood(event.target.value)} />
          <Input label = "Dirección" name="customer-address" maxLength={160} value={address}
            placeholder="Calle, número y referencias" onChange={(event) => setAddress(event.target.value)} />
        </div>
        <footer className="dialog-actions">
          <Button type="button" variant="quiet" disabled={saving} onClick={onClose}>Cancelar</Button>
          <Button type="submit" disabled={saving}>
            {saving ? 'Guardando…' : editing ? 'Guardar cambios' : 'Agregar cliente'}
          </Button>
        </footer>
      </form>
    </Dialog>
  );
}
