import type { HTMLAttributes, ReactNode } from 'react';

interface BadgeProps extends HTMLAttributes<HTMLSpanElement> {
  tone?: 'neutral' | 'warm' | 'success' | 'warning' | 'error';
  children: ReactNode;
}

export function Badge({ tone = 'neutral', className = '', children, ...props }: BadgeProps) {
  return <span className={`badge badge-${tone} ${className}`.trim()} {...props}>{children}</span>;
}
