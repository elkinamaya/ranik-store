import type { ChangeEvent } from 'react';
import { Select } from '../../components/ui/Select';
import { resolveReportPeriod, type ReportPeriod, type ReportPeriodPreset } from './reportPeriods';

const periodOptions = [
  { value: 'today', label: 'Hoy' },
  { value: 'last7', label: 'Últimos 7 días' },
  { value: 'last30', label: 'Últimos 30 días' },
  { value: 'month', label: 'Mes actual' },
  { value: 'custom', label: 'Rango personalizado' },
];

interface ReportPeriodControlsProps {
  period: ReportPeriod;
  onChange(period: ReportPeriod): void;
}

export function ReportPeriodControls({ period, onChange }: ReportPeriodControlsProps) {
  function changePreset(event: ChangeEvent<HTMLSelectElement>) {
    const preset = event.target.value as ReportPeriodPreset;
    if (preset === 'custom') {
      onChange({ ...period, preset });
      return;
    }
    onChange(resolveReportPeriod(preset));
  }

  function changeDate(field: 'from' | 'to', value: string) {
    onChange({ ...period, preset: 'custom', [field]: value });
  }

  return (
    <div className="report-period-controls" aria-label="Periodo del reporte">
      <Select label="Periodo" name="report-period" options={periodOptions} value={period.preset}
        onChange={changePreset} />
      {period.preset === 'custom' && (
        <>
          <label className="field">
            <span className="field-label">Desde</span>
            <input className="input" type="date" value={period.from}
              onChange={(event) => changeDate('from', event.target.value)} />
          </label>
          <label className="field">
            <span className="field-label">Hasta</span>
            <input className="input" type="date" value={period.to}
              onChange={(event) => changeDate('to', event.target.value)} />
          </label>
        </>
      )}
    </div>
  );
}
