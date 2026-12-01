import type { InputHTMLAttributes } from 'react';

interface InputProps extends InputHTMLAttributes<HTMLInputElement> {
  label: string;
  hint?: string;
  error?: string;
}

export function Input({ label, hint, error, id, className = '', ...props }: InputProps) {
  const inputId = id ?? props.name ?? label.toLowerCase().replace(/[^a-z0-9]+/g, '-');
  return (
    <div className="field">
      <label className="field-label" htmlFor={inputId}>{label}</label>
      <input id={inputId} className={`input ${error ? 'input-error' : ''} ${className}`.trim()}
        aria-invalid={Boolean(error)} aria-describedby={error ? `${inputId}-error` : hint ? `${inputId}-hint` : undefined} {...props} />
      {error && <span id={`${inputId}-error`} className="field-error">{error}</span>}
      {!error && hint && <span id={`${inputId}-hint`} className="field-hint">{hint}</span>}
    </div>
  );
}
