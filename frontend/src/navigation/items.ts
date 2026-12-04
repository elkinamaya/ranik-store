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
  { id: 'home', label: 'Inicio', to: '/', icon: HomeIcon },
  { id: 'catalog', label: 'Gestión de Productos', to: '/catalog/products', icon: CatalogIcon },
  { id: 'inventory', label: 'Inventario', to: '/inventory', icon: InventoryIcon },
  { id: 'orders', label: 'Historial de Pedidos', to: '/orders', icon: OrdersIcon },
  { id: 'customers', label: 'Clientes', to: '/customers', icon: CustomersIcon },
  { id: 'reports', label: 'Dashboard', to: '/reports', icon: ReportsIcon },
  { id: 'settings', label: 'Configuraciones', to: '/settings/store', icon: SettingsIcon },
];
