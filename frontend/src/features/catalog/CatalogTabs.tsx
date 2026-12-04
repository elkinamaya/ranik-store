import { NavLink } from 'react-router-dom';

export function CatalogTabs() {
  return (
    <nav className="catalog-tabs" aria-label="Secciones del catálogo">
      <NavLink to="/catalog/categories" className={({ isActive }) => `catalog-tab${isActive ? ' is-active' : ''}`}>
        Tipo de Café
      </NavLink>
      <NavLink to="/catalog/products" className={({ isActive }) => `catalog-tab${isActive ? ' is-active' : ''}`}>
        Productos
      </NavLink>
    </nav>
  );
}
