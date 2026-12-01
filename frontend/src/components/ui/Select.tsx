import type { SelectHTMLAttributes } from 'react';

export interface SelectOption {
  value: string;
  label: string;
  disabled?: boolean;
}

interface SelectProps extends SelectHTMLAttributes<HTMLSelectElement> {
  label: string;
  options: SelectOption[];
  placeholder?: string;
  error?: string;
}

export function Select({ label, options, placeholder, error, id, className = '', ...props }: SelectProps) {
  const selectId = id ?? props.name ?? label.toLowerCase().replace(/[^a-z0-9]+/g, '-');
  return (
    <div className="field">
      <label className="field-label" htmlFor={selectId}>{label}</label>
      <select id={selectId} className={`select ${error ? 'input-error' : ''} ${className}`.trim()}
        aria-invalid={Boolean(error)} aria-describedby={error ? `${selectId}-error` : undefined} {...props}>
        {placeholder && <option value="">{placeholder}</option>}
        {options.map((option) => <option key={option.value} value={option.value} disabled={option.disabled}>{option.label}</option>)}
      </select>
      {error && <span id={`${selectId}-error`} className="field-error">{error}</span>}
    </div>
  );
}
