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
  const [notes, setNotes] = useState(customer?.notes ?? '');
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
        notes: notes.trim() || null,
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
      title={editing ? 'Editar cliente' : 'Nuevo cliente'}
      description={editing ? 'Actualiza los datos de contacto.' : 'Registra los datos básicos de contacto.'}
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
          <div className="field customer-field-wide">
            <label className="field-label" htmlFor="customer-notes">Notas <span>(opcional)</span></label>
            <textarea
              id="customer-notes"
              name="customer-notes"
              className="textarea"
              rows={4}
              value={notes}
              placeholder="Información útil para atender al cliente"
              onChange={(event) => setNotes(event.target.value)}
            />
          </div>
        </div>
        <footer className="dialog-actions">
          <Button type="button" variant="quiet" disabled={saving} onClick={onClose}>Cancelar</Button>
          <Button type="submit" disabled={saving}>
            {saving ? 'Guardando…' : editing ? 'Guardar cambios' : 'Crear cliente'}
          </Button>
        </footer>
      </form>
    </Dialog>
  );
}
