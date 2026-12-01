import type { HTMLAttributes } from 'react';

interface StateProps extends HTMLAttributes<HTMLDivElement> {
  title: string;
  description?: string;
}

export function LoadingState({ title, description, className = '', ...props }: StateProps) {
  return <div className={`feedback-state loading-state ${className}`.trim()} role="status" {...props}>
    <span className="loading-indicator" aria-hidden="true" />
    <span><strong>{title}</strong>{description && <small>{description}</small>}</span>
  </div>;
}

export function EmptyState({ title, description, className = '', ...props }: StateProps) {
  return <div className={`feedback-state empty-state ${className}`.trim()} {...props}>
    <strong>{title}</strong>{description && <small>{description}</small>}
  </div>;
}

export function ErrorState({ title, description, className = '', children, ...props }: StateProps) {
  return <div className={`feedback-state error-state ${className}`.trim()} role="alert" {...props}>
    <strong>{title}</strong>{description && <small>{description}</small>}{children}
  </div>;
}
