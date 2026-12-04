import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ApiError } from '../../api/ApiError';
import { Badge } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { Card } from '../../components/ui/Card';
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/Feedback';
import { ProductFormDialog } from './ProductFormDialog';
import { CatalogTabs } from './CatalogTabs';
import { ProductContextTabs } from './ProductContextTabs';
import { categoryService } from './categoryService';
import { productService } from './productService';
import type { Category } from './categoryTypes';
import type { ProductBase, ProductBaseInput } from './productTypes';

function errorMessage(error: unknown) {
  return error instanceof ApiError ? error.message : 'No fue posible cargar el producto.';
}

export function ProductDetailPage() {
  const { productId = '' } = useParams();
  const [product, setProduct] = useState<ProductBase>();
  const [categories, setCategories] = useState<Category[]>([]);
  const [error, setError] = useState<string>();
  const [editing, setEditing] = useState(false);
  const [saving, setSaving] = useState(false);

  async function loadProduct() {
    setError(undefined);
    try {
      const [productResult, categoryResult] = await Promise.allSettled([productService.get(productId), categoryService.list()]);
      if (productResult.status === 'rejected') throw productResult.reason;
      const loadedProduct = productResult.value;
      setProduct(loadedProduct);
      if (categoryResult.status === 'fulfilled') setCategories(categoryResult.value);
    } catch (cause) {
      setError(errorMessage(cause));
    }
  }

  useEffect(() => { void loadProduct(); }, [productId]);

  async function save(value: ProductBaseInput) {
    setSaving(true);
    try {
      const updated = await productService.update(productId, value);
      setProduct(updated);
      setEditing(false);
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="product-detail-page">
      <CatalogTabs />
      {error && <ErrorState title={error}><Button variant="secondary" onClick={() => void loadProduct()}>Reintentar</Button></ErrorState>}
      {!product && !error && <LoadingState title="Cargando producto" description="Consultando el catálogo local…" />}
      {!product && error && <EmptyState title="No se pudo abrir el producto" description="Vuelve al catálogo e inténtalo de nuevo." />}
      {product && <>
        <header className="product-context-heading">
          <div>
            <Link className="back-to-products" to="/catalog/products">← Productos</Link>
            <p className="section-kicker">PRODUCTO BASE</p>
            <h2>{product.name}</h2>
            <p>{product.description || 'Administra los datos generales y las presentaciones comerciales de este café.'}</p>
          </div>
          <div className="product-heading-actions">
            <Badge tone={product.active ? 'success' : 'neutral'}>{product.active ? 'Activo' : 'Inactivo'}</Badge>
            <Button variant="secondary" onClick={() => setEditing(true)}>Editar datos</Button>
          </div>
        </header>
        <ProductContextTabs productId={product.id} />
        <Card className="product-detail-card">
          <h3>Información del producto</h3>
          <dl className="product-details-grid">
            <div><dt>Tipo de Café</dt><dd>{categories.find((item) => item.id === product.categoryId)?.name ?? 'No disponible'}</dd></div>
            <div><dt>Origen</dt><dd>{product.origin || '—'}</dd></div>
            <div><dt>Región</dt><dd>{product.region || '—'}</dd></div>
            <div><dt>Variedad</dt><dd>{product.variety || '—'}</dd></div>
            <div><dt>Proceso</dt><dd>{product.process || '—'}</dd></div>
            <div><dt>Perfil de tueste</dt><dd>{product.roastProfile || '—'}</dd></div>
            <div className="product-detail-wide"><dt>Notas de sabor</dt><dd>{product.flavorNotes || '—'}</dd></div>
          </dl>
          <div className="product-detail-footer">
            <Link className="button button-primary" to={`/catalog/products/${encodeURIComponent(product.id)}/variants`}>Administrar variantes</Link>
          </div>
        </Card>
        {editing && <ProductFormDialog product={product} categories={categories} saving={saving}
          onClose={() => setEditing(false)} onSave={save} />}
      </>}
    </div>
  );
}
