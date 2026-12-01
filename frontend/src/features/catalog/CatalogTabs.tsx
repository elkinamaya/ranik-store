import { NavLink } from 'react-router-dom';

export function CatalogTabs() {
  return (
    <nav className="catalog-tabs" aria-label="Secciones del catálogo">
      <NavLink to="/catalog/products" className={({ isActive }) => `catalog-tab${isActive ? ' is-active' : ''}`}>
        Productos
      </NavLink>
      <NavLink to="/catalog/categories" className={({ isActive }) => `catalog-tab${isActive ? ' is-active' : ''}`}>
        Categorías
      </NavLink>
    </nav>
  );
}
