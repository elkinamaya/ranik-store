import { useEffect, useState, type FormEvent } from 'react';
import { Button } from '../../components/ui/Button';
import { Card } from '../../components/ui/Card';
import { ErrorState, LoadingState } from '../../components/ui/Feedback';
import { Input } from '../../components/ui/Input';
import type { RanikBridge } from '../../api/contracts';
import { getStoreProfile, updateStoreProfile } from './storeProfileService';
import type { StoreDateFormat, StoreProfileUpdate } from './storeProfileTypes';
import { BackupSettingsPanel } from './BackupSettingsPanel';

const emptyProfile: StoreProfileUpdate = {
  commercialName: '',
  phone: '',
  whatsapp: '',
  address: '',
  city: '',
  department: '',
  receiptDetails: '',
  dateFormat: 'DD/MM/YYYY',
};

function bridge(): RanikBridge {
  const value = window.ranik as RanikBridge | undefined;
  if (!value) throw new Error('La comunicación segura con la aplicación no está disponible.');
  return value;
}

export function StoreSettingsPage() {
  const [values, setValues] = useState<StoreProfileUpdate>(emptyProfile);
  const [logoDataUrl, setLogoDataUrl] = useState<string | null>(null);
  const [hasLogo, setHasLogo] = useState(false);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [uploadingLogo, setUploadingLogo] = useState(false);
  const [error, setError] = useState('');
  const [logoError, setLogoError] = useState('');
  const [notice, setNotice] = useState('');

  async function loadProfile() {
    setLoading(true);
    setError('');
    try {
      const profile = await getStoreProfile();
      setValues({
        commercialName: profile.commercialName,
        phone: profile.phone ?? '',
        whatsapp: profile.whatsapp ?? '',
        address: profile.address ?? '',
        city: profile.city ?? '',
        department: profile.department ?? '',
        receiptDetails: profile.receiptDetails ?? '',
        dateFormat: profile.dateFormat,
      });
      setHasLogo(profile.hasLogo);
      setLoading(false);
      try {
        setLogoDataUrl(await bridge().getStoreLogo());
        setLogoError('');
      } catch {
        setLogoDataUrl(null);
        setLogoError('No fue posible cargar el logo guardado.');
      }
    } catch (loadError) {
      setError(loadError instanceof Error ? loadError.message : 'No fue posible consultar el perfil del negocio.');
      setLoading(false);
    }
  }

  useEffect(() => {
    void loadProfile();
  }, []);

  function updateField<K extends keyof StoreProfileUpdate>(field: K, value: StoreProfileUpdate[K]) {
    setValues((current) => ({ ...current, [field]: value }));
    setNotice('');
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSaving(true);
    setError('');
    setNotice('');
    try {
      const profile = await updateStoreProfile(values);
      setHasLogo(profile.hasLogo);
      setNotice('Los datos del negocio se guardaron correctamente.');
    } catch (saveError) {
      setError(saveError instanceof Error ? saveError.message : 'No fue posible guardar los datos del negocio.');
    } finally {
      setSaving(false);
    }
  }

  async function selectLogo() {
    setUploadingLogo(true);
    setError('');
    setNotice('');
    try {
      const result = await bridge().selectStoreLogo();
      if (!result.uploaded) return;
      setLogoDataUrl(await bridge().getStoreLogo());
      setHasLogo(true);
      setLogoError('');
      setNotice('El logo del negocio se actualizó correctamente.');
    } catch (uploadError) {
      setError(uploadError instanceof Error ? uploadError.message : 'No fue posible actualizar el logo.');
    } finally {
      setUploadingLogo(false);
    }
  }

  if (loading) return <LoadingState title="Cargando perfil del negocio" />;
  if (error && !values.commercialName) {
    return <ErrorState title="No fue posible abrir la configuración" description={error}>
      <Button type="button" variant="secondary" onClick={() => void loadProfile()}>Reintentar</Button>
    </ErrorState>;
  }

  return (
    <div className="store-settings-page">
      {error && <ErrorState title="No se guardaron todos los cambios" description={error} />}
      {notice && <p className="store-settings-notice" role="status">{notice}</p>}

      <Card as="section" className="store-settings-card" aria-labelledby="store-profile-heading">
        <div className="store-settings-section-heading">
          <div>
            <h2 id="store-profile-heading">Datos del establecimiento</h2>
            <p>Esta información se usa en la presentación y los comprobantes locales.</p>
          </div>
        </div>
        <form className="store-settings-form" onSubmit={(event) => void submit(event)}>
          <div className="store-settings-grid">
            <Input
              label="Nombre comercial"
              name="commercialName"
              value={values.commercialName}
              onChange={(event) => updateField('commercialName', event.target.value)}
              maxLength={160}
              required
              autoComplete="organization"
            />
            <Input
              label="Teléfono"
              name="phone"
              value={values.phone}
              onChange={(event) => updateField('phone', event.target.value)}
              maxLength={40}
              autoComplete="tel"
            />
            <Input
              label="WhatsApp"
              name="whatsapp"
              value={values.whatsapp}
              onChange={(event) => updateField('whatsapp', event.target.value)}
              maxLength={40}
              autoComplete="tel"
            />
            <Input
              label="Ciudad"
              name="city"
              value={values.city}
              onChange={(event) => updateField('city', event.target.value)}
              maxLength={100}
              autoComplete="address-level2"
            />
            <Input
              label="Departamento"
              name="department"
              value={values.department}
              onChange={(event) => updateField('department', event.target.value)}
              maxLength={100}
              autoComplete="address-level1"
            />
            <Input
              label="Dirección"
              name="address"
              value={values.address}
              onChange={(event) => updateField('address', event.target.value)}
              maxLength={255}
              autoComplete="street-address"
            />
            <label className="field store-settings-wide" htmlFor="receiptDetails">
              <span className="field-label">Datos para comprobantes</span>
              <textarea
                id="receiptDetails"
                name="receiptDetails"
                className="textarea"
                value={values.receiptDetails}
                onChange={(event) => updateField('receiptDetails', event.target.value)}
                maxLength={4000}
                rows={4}
              />
              <span className="field-hint">Información adicional que quieras mostrar en los comprobantes.</span>
            </label>
            <label className="field" htmlFor="dateFormat">
              <span className="field-label">Formato de fecha</span>
              <select
                id="dateFormat"
                name="dateFormat"
                className="select"
                value={values.dateFormat}
                onChange={(event) => updateField('dateFormat', event.target.value as StoreDateFormat)}
              >
                <option value="DD/MM/YYYY">DD/MM/AAAA</option>
                <option value="YYYY-MM-DD">AAAA-MM-DD</option>
              </select>
            </label>
            <div className="store-settings-fixed-value">
              <span className="field-label">Moneda</span>
              <span>COP — peso colombiano</span>
            </div>
            <div className="store-settings-fixed-value">
              <span className="field-label">Zona horaria</span>
              <span>America/Bogota</span>
            </div>
          </div>
          <div className="store-settings-actions">
            <Button type="submit" disabled={saving}>
              {saving ? 'Guardando…' : 'Guardar cambios'}
            </Button>
          </div>
        </form>
      </Card>

      <Card as="section" className="store-settings-card" aria-labelledby="store-logo-heading">
        <div className="store-settings-section-heading">
          <div>
            <h2 id="store-logo-heading">Logo del negocio</h2>
            <p>Selecciona un archivo PNG o JPEG de hasta 2 MB. Se guarda en el almacenamiento local de Ranik Store.</p>
          </div>
        </div>
        <div className="store-logo-controls">
          <div className="store-logo-preview" aria-label="Vista previa del logo">
            {logoDataUrl
              ? <img src={logoDataUrl} alt="Logo actual del negocio" />
              : <span>{hasLogo ? 'Logo no disponible' : 'Sin logo seleccionado'}</span>}
          </div>
          <div className="store-logo-actions">
            <Button type="button" variant="secondary" onClick={() => void selectLogo()} disabled={uploadingLogo}>
              {uploadingLogo ? 'Guardando logo…' : hasLogo ? 'Cambiar logo' : 'Seleccionar logo'}
            </Button>
            {logoError && <p className="field-error" role="alert">{logoError}</p>}
          </div>
        </div>
      </Card>
      <BackupSettingsPanel />
    </div>
  );
}
