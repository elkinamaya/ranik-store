import { NavLink } from 'react-router-dom';

interface ProductContextTabsProps {
  productId: string;
}

export function ProductContextTabs({ productId }: ProductContextTabsProps) {
  return (
    <nav className="product-context-tabs" aria-label="Secciones del producto">
      <NavLink end to={`/catalog/products/${encodeURIComponent(productId)}`} className={({ isActive }) => `catalog-tab${isActive ? ' is-active' : ''}`}>
        Datos del producto
      </NavLink>
      <NavLink to={`/catalog/products/${encodeURIComponent(productId)}/variants`} className={({ isActive }) => `catalog-tab${isActive ? ' is-active' : ''}`}>
        Variantes
      </NavLink>
    </nav>
  );
}
