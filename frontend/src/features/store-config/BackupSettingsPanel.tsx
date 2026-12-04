import { useEffect, useState } from 'react';
import { Button } from '../../components/ui/Button';
import { Card } from '../../components/ui/Card';
import { ErrorState, LoadingState } from '../../components/ui/Feedback';
import { Input } from '../../components/ui/Input';
import type { AutomaticBackupTaskStatus, RanikBridge } from '../../api/contracts';
import { createLocalBackup, getBackupHistory, type BackupHistoryEntry } from './backupService';

function bridge(): RanikBridge {
  const value = window.ranik as RanikBridge | undefined;
  if (!value) throw new Error('La comunicación segura con la aplicación no está disponible.');
  return value;
}

function formatDate(value: string | null) {
  if (!value) return 'Sin copias registradas';
  return new Intl.DateTimeFormat('es-CO', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

function labelFor(entry: BackupHistoryEntry) {
  if (entry.operation === 'RESTORE') return 'Restauración';
  if (entry.operation === 'EXPORT') return 'Exportación cifrada';
  return entry.triggerType === 'AUTOMATIC' ? 'Copia automática' : 'Copia manual';
}

function statusFor(entry: BackupHistoryEntry) {
  if (entry.status === 'SUCCESS') return 'Completada';
  if (entry.status === 'IN_PROGRESS') return 'En curso';
  if (entry.status === 'EXPIRED') return 'Eliminada por retención';
  return 'Fallida';
}

type PasswordStrength = 'weak' | 'acceptable' | 'strong';

function passwordStrength(password: string): PasswordStrength {
  if (!password) return 'weak';
  const normalized = password.normalize('NFKC').toLocaleLowerCase('es');
  const predictable = [
    '1234',
    '12345',
    '123456',
    'abcd',
    'abc123',
    'password',
    'contraseña',
    'ranik',
    'qwerty',
  ].some((pattern) => normalized.includes(pattern));
  const repeated = /(.)\1{2,}/.test(normalized);
  const sequence = /(0123|1234|2345|3456|4567|5678|6789|abcd|bcde|cdef)/i.test(normalized);
  const classes =
    (/[a-záéíóúüñ]/i.test(password) ? 1 : 0)
    + (/[A-ZÁÉÍÓÚÜÑ]/.test(password) ? 1 : 0)
    + (/[0-9]/.test(password) ? 1 : 0)
    + (/[^a-záéíóúüñ0-9]/i.test(password) ? 1 : 0);
  if (password.length < 12 || predictable || repeated || sequence) return 'weak';
  if (password.length >= 16 && classes >= 3) return 'strong';
  return 'acceptable';
}

function passwordStrengthLabel(strength: PasswordStrength) {
  if (strength === 'strong') return 'Fuerte';
  if (strength === 'acceptable') return 'Aceptable';
  return 'Débil';
}

export function BackupSettingsPanel() {
  const [history, setHistory] = useState<BackupHistoryEntry[]>([]);
  const [lastAutomatic, setLastAutomatic] = useState<BackupHistoryEntry | null>(null);
  const [taskStatus, setTaskStatus] = useState<AutomaticBackupTaskStatus>();
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState('');
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [exportPassword, setExportPassword] = useState('');
  const [exportPasswordConfirmation, setExportPasswordConfirmation] = useState('');
  const [showExportPassword, setShowExportPassword] = useState(false);
  const [showExportPasswordConfirmation, setShowExportPasswordConfirmation] = useState(false);
  const [restorePassword, setRestorePassword] = useState('');
  const [restoreFile, setRestoreFile] = useState<{ importId: string; fileName: string } | null>(null);

  async function refreshHistory() {
    const result = await getBackupHistory();
    setHistory(result.history);
    setLastAutomatic(result.lastAutomatic);
  }

  useEffect(() => {
    void refreshHistory()
      .catch((loadError: unknown) => {
        setError(loadError instanceof Error ? loadError.message : 'No fue posible consultar el historial de copias.');
      })
      .finally(() => setLoading(false));
    try {
      void bridge().getAutomaticBackupTaskStatus()
        .then(setTaskStatus)
        .catch(() => setTaskStatus(undefined));
    } catch {
      setTaskStatus(undefined);
    }
  }, []);

  const latestAutomaticAttempt = history.find(
    (entry) => entry.operation === 'LOCAL' && entry.triggerType === 'AUTOMATIC',
  );
  const exportStrength = passwordStrength(exportPassword);
  const passwordsMatch = exportPasswordConfirmation.length > 0
    && exportPassword === exportPasswordConfirmation;
  const passwordsDiffer = exportPasswordConfirmation.length > 0
    && exportPassword !== exportPasswordConfirmation;

  async function createManual() {
    setBusy('local');
    setError('');
    setNotice('');
    try {
      await createLocalBackup();
      await refreshHistory();
      setNotice('La copia local se creó correctamente.');
    } catch (backupError) {
      setError(backupError instanceof Error ? backupError.message : 'No fue posible crear la copia local.');
    } finally {
      setBusy('');
    }
  }

  async function exportEncrypted() {
    setBusy('export');
    setError('');
    setNotice('');
    if (!exportPassword) {
      setError('Escribe una contraseña para crear la copia cifrada.');
      setBusy('');
      return;
    }
    if (exportPassword !== exportPasswordConfirmation) {
      setError('Las contraseñas no coinciden.');
      setBusy('');
      return;
    }
    try {
      const result = await bridge().exportEncryptedBackup(exportPassword);
      setExportPassword('');
      setExportPasswordConfirmation('');
      setShowExportPassword(false);
      setShowExportPasswordConfirmation(false);
      if (result.saved) {
        await refreshHistory();
        setNotice('La copia cifrada se guardó correctamente.');
      }
    } catch (exportError) {
      setError(exportError instanceof Error ? exportError.message : 'No fue posible exportar la copia cifrada.');
    } finally {
      setBusy('');
    }
  }

  async function selectRestoreFile() {
    setBusy('select');
    setError('');
    setNotice('');
    try {
      const result = await bridge().selectBackupForRestore();
      if (result.selected && result.importId && result.fileName) {
        setRestoreFile({ importId: result.importId, fileName: result.fileName });
        setRestorePassword('');
      }
    } catch (selectionError) {
      setError(selectionError instanceof Error ? selectionError.message : 'No fue posible seleccionar la copia.');
    } finally {
      setBusy('');
    }
  }

  async function restore() {
    if (!restoreFile) return;
    if (!window.confirm(
      'La restauración reemplazará los datos actuales del negocio. Antes se creará una copia local del estado actual. ¿Deseas continuar?',
    )) return;

    setBusy('restore');
    setError('');
    setNotice('');
    try {
      const result = await bridge().restoreBackup({
        ...restoreFile,
        password: restorePassword,
      });
      setRestorePassword('');
      setRestoreFile(null);
      await refreshHistory();
      setNotice(
        result.safetyBackupCreated
          ? 'La copia se restauró correctamente. Se conservó una copia previa del estado anterior.'
          : 'La copia se restauró correctamente.',
      );
    } catch (restoreError) {
      setError(restoreError instanceof Error ? restoreError.message : 'No fue posible restaurar la copia.');
    } finally {
      setBusy('');
    }
  }

  async function restoreLocal(entry: BackupHistoryEntry) {
    if (!entry.path) {
      setError('No se encontró la ubicación de esta copia local.');
      return;
    }
    if (!window.confirm(
      'La restauración reemplazará los datos actuales del negocio con los contenidos de esta copia local. Antes se creará una copia de seguridad preventiva. ¿Deseas continuar?',
    )) return;
    setBusy('restore-local');
    setError('');
    setNotice('');
    try {
      const result = await bridge().restoreLocalBackup(entry.id);
      await refreshHistory();
      setNotice(
        result.safetyBackupCreated
          ? 'La copia local se restauró correctamente. Se conservó una copia previa del estado anterior.'
          : 'La copia local se restauró correctamente.',
      );
    } catch (restoreError) {
      setError(restoreError instanceof Error ? restoreError.message : 'No fue posible restaurar la copia local.');
    } finally {
      setBusy('');
    }
  }

  if (loading) return <LoadingState title="Cargando historial de copias" />;

  return (
    <Card as="section" className="store-settings-card backup-settings-card" aria-labelledby="backup-settings-heading">
      <div className="store-settings-section-heading">
        <div>
          <h2 id="backup-settings-heading">Copias de seguridad</h2>
          <p>Las copias locales incluyen la base de datos, el logo y los archivos del negocio.</p>
        </div>
      </div>

      {error && <ErrorState title="No se completó la operación" description={error} />}
      {notice && <p className="store-settings-notice" role="status">{notice}</p>}

      <div className="backup-last-automatic">
        <span className="field-label">Última copia automática</span>
        <span>{formatDate(lastAutomatic?.completedAt ?? null)}</span>
      </div>

      <div className={`backup-schedule-status${taskStatus ? ` is-${taskStatus.state.toLowerCase().replaceAll('_', '-')}` : ''}`} role="status">
        <strong>Programación diaria</strong>
        <span>{taskStatus?.message ?? 'Estado de programación no disponible en esta vista.'}</span>
      </div>

      {latestAutomaticAttempt?.status === 'FAILED' && (
        <ErrorState
          title="Error al ejecutar una copia automática"
          description="La última ejecución no se completó. Consulta el historial para ver el estado; las copias manuales siguen disponibles."
        />
      )}

      <div className="backup-actions">
        <Button type="button" onClick={() => void createManual()} disabled={busy !== ''}>
          {busy === 'local' ? 'Creando copia…' : 'Crear copia local'}
        </Button>
      </div>

      <div className="backup-encrypted-section">
        <h3>Exportar copia cifrada</h3>
        <p>Protege el archivo con una contraseña que deberás conservar para poder restaurarlo.</p>
        <p className="backup-password-recommendation">
          Utiliza una contraseña de al menos 12 caracteres o una frase de varias palabras. Evita utilizar contraseñas que ya uses en otros servicios.
        </p>
        <div className="backup-password-form">
          <div className="backup-password-field">
            <label className="field-label" htmlFor="backup-export-password">Contraseña de la copia</label>
            <div className="password-input-row">
              <input
                id="backup-export-password"
                className="input"
                name="backup-export-password"
                type={showExportPassword ? 'text' : 'password'}
                autoComplete="new-password"
                value={exportPassword}
                minLength={12}
                maxLength={256}
                aria-describedby="backup-password-strength backup-password-recommendation"
                onChange={(event) => setExportPassword(event.target.value)}
              />
              <button
                type="button"
                className="password-visibility-button"
                aria-label={showExportPassword ? 'Ocultar contraseña' : 'Mostrar contraseña'}
                title={showExportPassword ? 'Ocultar contraseña' : 'Mostrar contraseña'}
                onClick={() => setShowExportPassword((visible) => !visible)}
              >
                {showExportPassword ? 'Ocultar' : 'Mostrar'}
              </button>
            </div>
            <span id="backup-password-recommendation" className="field-hint">
              Longitud recomendada: al menos 12 caracteres.
            </span>
            {exportPassword && (
              <div className={`password-strength is-${exportStrength}`} id="backup-password-strength" role="status">
                <span className="password-strength-track" aria-hidden="true">
                  <span />
                </span>
                <strong>Fortaleza: {passwordStrengthLabel(exportStrength)}</strong>
              </div>
            )}
          </div>

          <div className="backup-password-field">
            <label className="field-label" htmlFor="backup-export-password-confirm">Confirmar contraseña</label>
            <div className="password-input-row">
              <input
                id="backup-export-password-confirm"
                className={`input${passwordsDiffer ? ' input-error' : ''}`}
                name="backup-export-password-confirm"
                type={showExportPasswordConfirmation ? 'text' : 'password'}
                autoComplete="new-password"
                value={exportPasswordConfirmation}
                minLength={12}
                maxLength={256}
                aria-invalid={passwordsDiffer}
                aria-describedby={passwordsDiffer ? 'backup-password-confirm-error' : undefined}
                onChange={(event) => setExportPasswordConfirmation(event.target.value)}
              />
              <button
                type="button"
                className="password-visibility-button"
                aria-label={showExportPasswordConfirmation ? 'Ocultar confirmación' : 'Mostrar confirmación'}
                title={showExportPasswordConfirmation ? 'Ocultar confirmación' : 'Mostrar confirmación'}
                onClick={() => setShowExportPasswordConfirmation((visible) => !visible)}
              >
                {showExportPasswordConfirmation ? 'Ocultar' : 'Mostrar'}
              </button>
            </div>
            {passwordsDiffer && (
              <span id="backup-password-confirm-error" className="field-error">Las contraseñas no coinciden.</span>
            )}
            {passwordsMatch && (
              <span className="password-match" role="status">Las contraseñas coinciden.</span>
            )}
          </div>

          <p className="backup-password-warning">
            Si olvidas esta contraseña, Ranik Store no podrá recuperar la información cifrada.
          </p>
          <Button
            type="button"
            variant="secondary"
            disabled={busy !== '' || exportPassword.length < 12 || exportPassword.length > 256
              || exportPasswordConfirmation.length < 12 || exportPassword !== exportPasswordConfirmation}
            onClick={() => void exportEncrypted()}
          >
            {busy === 'export' ? 'Exportando…' : 'Exportar copia'}
          </Button>
        </div>
      </div>

      <div className="backup-encrypted-section">
        <h3>Restaurar una copia cifrada</h3>
        <p>Al restaurar, los datos actuales serán reemplazados. Primero se guardará una copia local preventiva.</p>
        <Button
          type="button"
          variant="secondary"
          disabled={busy !== ''}
          onClick={() => void selectRestoreFile()}
        >
          {busy === 'select' ? 'Leyendo archivo…' : 'Seleccionar archivo de copia'}
        </Button>
        {restoreFile && (
          <div className="backup-form-row backup-restore-form">
            <p className="backup-selected-file" title={restoreFile.fileName}>{restoreFile.fileName}</p>
            <Input
              label="Contraseña de la copia"
              name="backup-restore-password"
              type="password"
              autoComplete="current-password"
              value={restorePassword}
              onChange={(event) => setRestorePassword(event.target.value)}
              minLength={12}
              maxLength={256}
            />
            <Button
              type="button"
              variant="danger"
              disabled={busy !== '' || restorePassword.length < 12 || restorePassword.length > 256}
              onClick={() => void restore()}
            >
              {busy === 'restore' ? 'Restaurando…' : 'Restaurar y reemplazar datos'}
            </Button>
          </div>
        )}
      </div>

      <div className="backup-history">
        <h3>Historial reciente</h3>
        {history.length === 0
          ? <p>Aún no hay copias registradas.</p>
          : (
            <ul>
              {history.map((entry) => (
                <li key={entry.id}>
                  <div>
                    <strong>{labelFor(entry)}</strong>
                    <span>{formatDate(entry.completedAt ?? entry.startedAt)}</span>
                    {entry.operation === 'LOCAL' && entry.status === 'SUCCESS' && entry.path && (
                      <>
                        <small className="backup-local-path" title={entry.path}>{entry.path}</small>
                        <button
                          type="button"
                          className="backup-copy-path"
                          onClick={() => {
                            void navigator.clipboard.writeText(entry.path!)
                              .then(() => setNotice('La ruta de la copia se copió al portapapeles.'))
                              .catch(() => setError('No fue posible copiar la ruta de la copia.'));
                          }}
                        >
                          Copiar ruta
                        </button>
                        <button
                          type="button"
                          className="backup-copy-path"
                          disabled={busy !== ''}
                          onClick={() => void restoreLocal(entry)}
                        >
                          Restaurar copia local
                        </button>
                      </>
                    )}
                  </div>
                  <div className="backup-history-status">
                    <span>{statusFor(entry)}</span>
                    {entry.errorSummary && (
                      <small>
                        {entry.triggerType === 'AUTOMATIC' && entry.operation === 'LOCAL' && entry.status === 'FAILED'
                          ? 'Revisa el registro de diagnóstico para conocer los detalles.'
                          : entry.errorSummary}
                      </small>
                    )}
                  </div>
                </li>
              ))}
            </ul>
          )}
      </div>
    </Card>
  );
}
