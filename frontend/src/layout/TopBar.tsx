import { useLocation } from 'react-router-dom';
import { PageHeader } from '../components/ui/PageHeader';

export function TopBar() {
  const { pathname } = useLocation();
  const isProducts = pathname.startsWith('/catalog/products');
  const isVariants = pathname.endsWith('/variants');
  const isCategories = pathname.startsWith('/catalog/categories');
  const isInventory = pathname.startsWith('/inventory');
  const isInventoryDetail = /^\/inventory\/variants\/[^/]+$/.test(pathname);
  const isCustomers = pathname.startsWith('/customers');
  const isCustomerDetail = /^\/customers\/[^/]+$/.test(pathname);
  const isOrders = pathname.startsWith('/orders');
  const isOrderDetail = /^\/orders\/[^/]+$/.test(pathname);
  const isDashboard = pathname === '/';
  const isReports = pathname.startsWith('/reports');
  const isSettings = pathname.startsWith('/settings');
  const isCatalog = isProducts || isCategories;

  return (
    <header className="topbar">
      <PageHeader
        section={isCatalog ? 'CATÁLOGO' : isInventory ? 'INVENTARIO' : isCustomers ? 'CLIENTES' : isOrders ? 'PEDIDOS' : isReports ? 'REPORTES' : isSettings ? 'CONFIGURACIÓN' : isDashboard ? 'DASHBOARD' : 'INICIO'}
        title={isDashboard ? 'Resumen de la tienda' : isReports ? 'Reportes' : isSettings ? 'Perfil del negocio' : isOrderDetail ? 'Detalle del pedido' : isOrders ? 'Pedidos' : isCustomerDetail ? 'Detalle del cliente' : isCustomers ? 'Clientes' : isInventoryDetail ? 'Detalle de inventario' : isInventory ? 'Inventario' : isVariants ? 'Variantes comerciales' : isProducts ? 'Productos' : isCategories ? 'Categorías' : 'Inicio'}
        description={isDashboard ? 'Ventas, recaudos, saldos pendientes e inventario.' : isReports ? 'Consulta y exporta información operativa de la tienda.' : isSettings ? 'Actualiza los datos comerciales que aparecen en la operación local.' : isOrderDetail ? 'Consulta el pedido y gestiona su preparación y entrega.' : isOrders ? 'Registra pedidos y sigue su ciclo de vida.' : isCustomerDetail ? 'Consulta los datos de contacto y el estado del cliente.' : isCustomers ? 'Administra los datos de contacto de tus clientes.' : isInventoryDetail ? 'Consulta el saldo físico y el historial de movimientos de una variante.' : isInventory ? 'Consulta existencias y registra movimientos de inventario.' : isVariants ? 'Gestiona las presentaciones de cada producto base.' : isProducts ? 'Administra los cafés de tu catálogo.' : isCategories ? 'Organiza las categorías de tus cafés.' : 'Tu espacio de trabajo para Ranik Store.'}
      />
      <div className="topbar-context" aria-hidden="true">
        <span className="topbar-context-line" />
        <span>Gestión local</span>
      </div>
    </header>
  );
}
