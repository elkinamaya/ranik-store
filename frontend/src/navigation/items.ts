import type { ComponentType } from 'react';
import {
  HomeIcon,
  CatalogIcon,
  InventoryIcon,
  OrdersIcon,
  CustomersIcon,
  ReportsIcon,
  SettingsIcon,
} from './Icon';

export interface NavigationItem {
  id: string;
  label: string;
  to?: string;
  icon: ComponentType<{ size?: number }>;
}

export const navigationItems: NavigationItem[] = [
  { id: 'home', label: 'Dashboard', to: '/', icon: HomeIcon },
  { id: 'catalog', label: 'Productos', to: '/catalog/products', icon: CatalogIcon },
  { id: 'categories', label: 'Categorías', to: '/catalog/categories', icon: CatalogIcon },
  { id: 'inventory', label: 'Inventario', to: '/inventory', icon: InventoryIcon },
  { id: 'orders', label: 'Pedidos', to: '/orders', icon: OrdersIcon },
  { id: 'customers', label: 'Clientes', to: '/customers', icon: CustomersIcon },
  { id: 'reports', label: 'Reportes', to: '/reports', icon: ReportsIcon },
  { id: 'settings', label: 'Configuración', to: '/settings/store', icon: SettingsIcon },
];
