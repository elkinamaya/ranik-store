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
  const isNewOrder = pathname === '/orders/new';

  return (
    <header className="topbar">
      <PageHeader
        title={isDashboard ? 'Tu gestión' : isReports ? 'Dashboard' : isSettings ? 'Perfil del negocio' : isNewOrder ? 'Agregar Pedido' : isOrderDetail ? 'Detalle del pedido' : isOrders ? 'Historial de Pedidos' : isCustomerDetail ? 'Detalle del cliente' : isCustomers ? 'Clientes' : isInventoryDetail ? 'Detalle de inventario' : isInventory ? 'Inventario' : isVariants ? 'Variantes comerciales' : isProducts ? 'Gestión de Productos' : isCategories ? 'Tipo de Café' : 'Inicio'}
        description={isDashboard ? 'Ventas, recaudos, saldos pendientes e inventario.' : isReports ? 'Consulta y exporta información operativa de la tienda.' : isSettings ? 'Actualiza los datos comerciales que aparecen en la operación local.' : isNewOrder ? 'Registra un pedido y sus datos de entrega.' : isOrderDetail ? 'Consulta el pedido y gestiona su preparación y entrega.' : isOrders ? 'Consulta pedidos y sigue su ciclo de vida.' : isCustomerDetail ? 'Consulta los datos de contacto y el estado del cliente.' : isCustomers ? 'Administra los datos de contacto de tus clientes.' : isInventoryDetail ? 'Consulta el saldo físico y el historial de movimientos de una variante.' : isInventory ? 'Consulta existencias y registra movimientos de inventario.' : isVariants ? 'Gestiona las presentaciones de cada producto base.' : isProducts ? 'Administra los tipos de café, productos y variantes.' : isCategories ? 'Organiza los tipos de café del catálogo.' : 'Tu espacio de trabajo para Ranik Store.'}
      />
      <div className="topbar-context" aria-hidden="true">
        <span className="topbar-context-line" />
        <span>Gestión local</span>
      </div>
    </header>
  );
}
