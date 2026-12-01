import type { ReactNode } from 'react';

interface PageHeaderProps {
  section?: string;
  title: string;
  description?: string;
  actions?: ReactNode;
}

export function PageHeader({ section = 'INICIO', title, description, actions }: PageHeaderProps) {
  return (
    <div className="page-header">
      <div>
        <p className="page-breadcrumb">RANIK STORE <span>/</span> {section}</p>
        <h1>{title}</h1>
        {description && <p className="page-header-description">{description}</p>}
      </div>
      <div className="page-actions">{actions}</div>
    </div>
  );
}
