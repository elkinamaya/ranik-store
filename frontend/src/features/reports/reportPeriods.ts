export type ReportPeriodPreset = 'today' | 'last7' | 'last30' | 'month' | 'custom';

export interface ReportPeriod {
  preset: ReportPeriodPreset;
  from: string;
  to: string;
}

function todayInBogota(): string {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'America/Bogota',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(new Date());
  const part = (type: string) => parts.find((item) => item.type === type)?.value ?? '';
  return `${part('year')}-${part('month')}-${part('day')}`;
}

function shiftDate(value: string, days: number): string {
  const [year, month, day] = value.split('-').map(Number);
  return new Date(Date.UTC(year, month - 1, day + days)).toISOString().slice(0, 10);
}

export function resolveReportPeriod(preset: ReportPeriodPreset, from?: string, to?: string): ReportPeriod {
  const today = todayInBogota();
  switch (preset) {
    case 'last7':
      return { preset, from: shiftDate(today, -6), to: today };
    case 'last30':
      return { preset, from: shiftDate(today, -29), to: today };
    case 'month':
      return { preset, from: `${today.slice(0, 7)}-01`, to: today };
    case 'custom':
      return { preset, from: from ?? today, to: to ?? today };
    default:
      return { preset: 'today', from: today, to: today };
  }
}

export function isValidReportPeriod(period: Pick<ReportPeriod, 'from' | 'to'>): boolean {
  return /^\d{4}-\d{2}-\d{2}$/.test(period.from)
    && /^\d{4}-\d{2}-\d{2}$/.test(period.to)
    && period.from <= period.to;
}
