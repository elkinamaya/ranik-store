import { Navigate, Route, Routes } from 'react-router-dom';
import { AppShell } from './layout/AppShell';
import { DashboardPage } from './features/reports/DashboardPage';
import { ReportsPage } from './features/reports/ReportsPage';
import { CategoriesPage } from './features/catalog/CategoriesPage';
import { ProductsPage } from './features/catalog/ProductsPage';
import { ProductDetailPage } from './features/catalog/ProductDetailPage';
import { ProductVariantsPage } from './features/catalog/ProductVariantsPage';
import { InventoryPage } from './features/inventory/InventoryPage';
import { InventoryDetailPage } from './features/inventory/InventoryDetailPage';
import { CustomersPage } from './features/customers/CustomersPage';
import { CustomerDetailPage } from './features/customers/CustomerDetailPage';
import { OrdersPage } from './features/orders/OrdersPage';
import { NewOrderPage } from './features/orders/NewOrderPage';
import { OrderDetailPage } from './features/orders/OrderDetailPage';
import { StoreSettingsPage } from './features/store-config/StoreSettingsPage';

export default function App() {
  return (
    <Routes>
      <Route element={<AppShell />}>
        <Route index element={<DashboardPage />} />
        <Route path="reports" element={<ReportsPage />} />
        <Route path="catalog/products/:productId/variants" element={<ProductVariantsPage />} />
        <Route path="catalog/products/:productId" element={<ProductDetailPage />} />
        <Route path="catalog/products" element={<ProductsPage />} />
        <Route path="catalog/categories" element={<CategoriesPage />} />
        <Route path="inventory" element={<InventoryPage />} />
        <Route path="inventory/variants/:variantId" element={<InventoryDetailPage />} />
        <Route path="customers" element={<CustomersPage />} />
        <Route path="customers/:customerId" element={<CustomerDetailPage />} />
        <Route path="orders" element={<OrdersPage />} />
        <Route path="orders/new" element={<NewOrderPage />} />
        <Route path="orders/:orderId" element={<OrderDetailPage />} />
        <Route path="settings/store" element={<StoreSettingsPage />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Route>
    </Routes>
  );
}
