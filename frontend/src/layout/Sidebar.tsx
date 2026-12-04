import { Link, NavLink } from 'react-router-dom';
import { useEffect, useState } from 'react';
import type { PingResult, RanikBridge } from '../api/contracts';
import { navigationItems } from '../navigation/items';
import { OrdersIcon } from '../navigation/Icon';

export function Sidebar() {
  const [connection, setConnection] = useState<'checking' | 'connected' | 'error'>('checking');
  const [connectionMessage, setConnectionMessage] = useState('Verificando servicio local');

  useEffect(() => {
    let mounted = true;
    const bridge = window.ranik as RanikBridge | undefined;
    if (!bridge?.ping) {
      setConnection('error');
      setConnectionMessage('Vista previa sin conexión local');
      return () => { mounted = false; };
    }

    bridge.ping().then((result: PingResult) => {
      if (!mounted) return;
      setConnection(result.ok ? 'connected' : 'error');
      setConnectionMessage(result.ok ? 'Servicio local conectado' : 'Servicio local no disponible');
    }).catch(() => {
      if (!mounted) return;
      setConnection('error');
      setConnectionMessage('Servicio local no disponible');
    });
    return () => { mounted = false; };
  }, []);

  return (
    <aside className="sidebar" aria-label="Navegación principal">
      <div className="brand">
        <div className="brand-mark" aria-hidden="true">R</div>
        <div className="brand-copy">
          <span className="brand-name">Ranik Store</span>
          <span className="brand-caption">Administración de café</span>
        </div>
      </div>

      <Link
        to="/orders/new"
        className="sidebar-primary-action"
        aria-label="Agregar Pedido"
        title="Agregar Pedido"
      >
        <OrdersIcon size={18} />
        <span>Agregar Pedido</span>
      </Link>

      <div className="sidebar-divider" />
      <p className="nav-label">ESPACIO DE TRABAJO</p>
      <nav className="nav-list">
        {navigationItems.map((item) => {
          const IconComponent = item.icon;
          if (item.to) {
            return (
              <NavLink
                key={item.id}
                to={item.to}
                end={item.id !== 'inventory' && item.id !== 'customers'}
                data-nav-id={item.id}
                className={({ isActive }) => `nav-item${isActive ? ' is-active' : ''}`}
              >
                <IconComponent size={18} />
                <span>{item.label}</span>
              </NavLink>
            );
          }
          return (
            <button
              key={item.id}
              type="button"
              className="nav-item nav-item-disabled"
              data-nav-id={item.id}
              disabled
              title="Estará disponible en una próxima etapa"
              aria-label={`${item.label}, próximamente`}
            >
              <IconComponent size={18} />
              <span>{item.label}</span>
              <span className="nav-soon">Próximamente</span>
            </button>
          );
        })}
      </nav>

      <div className="sidebar-bottom">
        <div className="sidebar-divider" />
        <div className="connection-state" role="status" aria-live="polite">
          <span className={`connection-dot ${connection}`} aria-hidden="true" />
          <span id="backend-status" data-status={connection === 'checking' ? 'checking' : connection === 'connected' ? 'ok' : 'error'}>
            {connectionMessage}
          </span>
        </div>
        <span className="sidebar-version">Ranik Store · Local</span>
      </div>
    </aside>
  );
}
