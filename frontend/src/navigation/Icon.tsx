import type { SVGProps } from 'react';

interface IconProps extends SVGProps<SVGSVGElement> {
  size?: number;
}

function BaseIcon({ size = 18, children, ...props }: IconProps) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor"
      strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" {...props}>
      {children}
    </svg>
  );
}

export function HomeIcon(props: IconProps) { return <BaseIcon {...props}><path d="m3 10 9-7 9 7" /><path d="M5 9v11h14V9M9 20v-6h6v6" /></BaseIcon>; }
export function CatalogIcon(props: IconProps) { return <BaseIcon {...props}><path d="M4 7.5 12 3l8 4.5-8 4.5-8-4.5Z" /><path d="M4 12l8 4.5 8-4.5M4 16.5l8 4.5 8-4.5M12 12v9" /></BaseIcon>; }
export function InventoryIcon(props: IconProps) { return <BaseIcon {...props}><path d="M4 7h16l1 13H3L4 7Z" /><path d="M8 7a4 4 0 0 1 8 0M8 12h8" /></BaseIcon>; }
export function OrdersIcon(props: IconProps) { return <BaseIcon {...props}><path d="M6 3h12l2 3v15H4V6l2-3Z" /><path d="M4 7h16M8 11h8M8 15h6" /></BaseIcon>; }
export function CustomersIcon(props: IconProps) { return <BaseIcon {...props}><circle cx="9" cy="8" r="3" /><path d="M3 20v-1a6 6 0 0 1 12 0v1H3ZM16 5a3 3 0 0 1 0 6M18 14a5 5 0 0 1 3 5v1h-3" /></BaseIcon>; }
export function ReportsIcon(props: IconProps) { return <BaseIcon {...props}><path d="M4 20V10M10 20V4M16 20v-7M22 20H2" /></BaseIcon>; }
export function SettingsIcon(props: IconProps) { return <BaseIcon {...props}><path d="M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8Z" /><path d="m19.4 15 .1.1 1.4 1.1-1.4 2.4-1.7-.6a8 8 0 0 1-1.5.9l-.3 1.8h-2.8l-.3-1.8a8 8 0 0 1-1.5-.9l-1.7.6-1.4-2.4 1.4-1.1a7 7 0 0 1 0-1.8l-1.4-1.1 1.4-2.4 1.7.6a8 8 0 0 1 1.5-.9l.3-1.8h2.8l.3 1.8a8 8 0 0 1 1.5.9l1.7-.6 1.4 2.4-1.4 1.1a7 7 0 0 1 0 1.8Z" transform="translate(-1 -1)" /></BaseIcon>; }

export const Icon = { HomeIcon, CatalogIcon, InventoryIcon, OrdersIcon, CustomersIcon, ReportsIcon, SettingsIcon };
