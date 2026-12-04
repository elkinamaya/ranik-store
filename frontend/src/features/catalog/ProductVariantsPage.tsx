import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ApiError } from '../../api/ApiError';
import { Badge } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { Card } from '../../components/ui/Card';
import { Dialog } from '../../components/ui/Dialog';
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/Feedback';
import { Input } from '../../components/ui/Input';
import { Select } from '../../components/ui/Select';
import { Toast } from '../../components/ui/Toast';
import { CatalogTabs } from './CatalogTabs';
import { ProductContextTabs } from './ProductContextTabs';
import { productService } from './productService';
import { variantService } from './variantService';
import { VariantFormDialog } from './VariantFormDialog';
import type { ProductBase } from './productTypes';
import type { ProductVariant, ProductVariantInput, ProductVariantListQuery, ProductVariantPage } from './variantTypes';

type VariantDialog = { mode: 'create' } | { mode: 'edit'; variant: ProductVariant } | { mode: 'deactivate'; variant: ProductVariant };
type SortField = ProductVariantListQuery['sort'];
const PAGE_SIZES = [10, 20, 50, 100];
const activeOptions = [{ value: 'ALL', label: 'Todos los estados' }, { value: 'ACTIVE', label: 'Activas' }, { value: 'INACTIVE', label: 'Inactivas' }];
const sortOptions: { value: SortField; label: string }[] = [
  { value: 'sku', label: 'SKU' }, { value: 'presentationGrams', label: 'Peso' }, { value: 'priceCop', label: 'Precio' },
];
const money = new Intl.NumberFormat('es-CO', { style: 'currency', currency: 'COP', maximumFractionDigits: 0 });

function message(error: unknown) {
  return error instanceof ApiError ? error.message : 'No fue posible consultar las variantes.';
}

export function ProductVariantsPage() {
  const { productId = '' } = useParams();
  const [product, setProduct] = useState<ProductBase>();
  const [productError, setProductError] = useState<string>();
  const [pageData, setPageData] = useState<ProductVariantPage>();
  const [pageError, setPageError] = useState<string>();
  const [loading, setLoading] = useState(true);
  const [sku, setSku] = useState('');
  const [debouncedSku, setDebouncedSku] = useState('');
  const [activeFilter, setActiveFilter] = useState<'ALL' | 'ACTIVE' | 'INACTIVE'>('ALL');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [sort, setSort] = useState<SortField>('sku');
  const [direction, setDirection] = useState<'asc' | 'desc'>('asc');
  const [dialog, setDialog] = useState<VariantDialog | null>(null);
  const [saving, setSaving] = useState(false);
  const [loadingEditId, setLoadingEditId] = useState<string>();
  const [reloadKey, setReloadKey] = useState(0);
  const [toast, setToast] = useState<string>();
  const requestSequence = useRef(0);

  useEffect(() => {
    const timer = window.setTimeout(() => setDebouncedSku(sku.trim()), 300);
    return () => window.clearTimeout(timer);
  }, [sku]);

  useEffect(() => {
    let mounted = true;
    productService.get(productId).then((loaded) => { if (mounted) setProduct(loaded); })
      .catch((error: unknown) => { if (mounted) setProductError(message(error)); });
    return () => { mounted = false; };
  }, [productId]);

  const loadVariants = useCallback(async () => {
    const sequence = ++requestSequence.current;
    setLoading(true);
    setPageError(undefined);
    try {
      const result = await variantService.list(productId, {
        ...(debouncedSku ? { sku: debouncedSku } : {}),
        ...(activeFilter === 'ALL' ? {} : { active: activeFilter === 'ACTIVE' }),
        page, size, sort, direction,
      });
      if (sequence !== requestSequence.current) return;
      if (result.totalPages > 0 && page >= result.totalPages) {
        setPage(result.totalPages - 1);
        return;
      }
      setPageData(result);
    } catch (error) {
      if (sequence === requestSequence.current) setPageError(message(error));
    } finally {
      if (sequence === requestSequence.current) setLoading(false);
    }
  }, [activeFilter, debouncedSku, direction, page, productId, reloadKey, size, sort]);

  useEffect(() => {
    void loadVariants();
    return () => { requestSequence.current += 1; };
  }, [loadVariants]);

  const rows = pageData?.content ?? [];
  const totalPages = pageData?.totalPages ?? 0;
  const countText = useMemo(() => loading ? 'Cargando variantes…' : `Mostrando ${rows.length} de ${pageData?.totalElements ?? 0} variantes`, [loading, pageData?.totalElements, rows.length]);

  async function saveVariant(value: ProductVariantInput) {
    if (!product || !dialog || dialog.mode === 'deactivate') return;
    setSaving(true);
    try {
      if (dialog.mode === 'create') {
        await variantService.create(product.id, value);
        setToast('Variante creada correctamente.');
      } else {
        await variantService.update(dialog.variant.id, value);
        setToast('Cambios de variante guardados.');
      }
      setDialog(null);
      setPage(0);
      setReloadKey((key) => key + 1);
    } finally {
      setSaving(false);
    }
  }

  async function editVariant(row: ProductVariant) {
    setLoadingEditId(row.id);
    try {
      setDialog({ mode: 'edit', variant: await variantService.get(row.id) });
    } catch (error) {
      setPageError(message(error));
    } finally {
      setLoadingEditId(undefined);
    }
  }

  async function activateVariant(variant: ProductVariant) {
    try {
      await variantService.setActive(variant.id, true);
      setToast('Variante activada.');
      setReloadKey((key) => key + 1);
    } catch (error) {
      setPageError(message(error));
    }
  }

  async function deactivateVariant() {
    if (!dialog || dialog.mode !== 'deactivate') return;
    setSaving(true);
    try {
      await variantService.setActive(dialog.variant.id, false);
      setDialog(null);
      setToast('Variante desactivada. El registro se conserva.');
      setReloadKey((key) => key + 1);
    } catch (error) {
      setPageError(message(error));
      setDialog(null);
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="product-variants-page">
      <CatalogTabs />
      {productError && <ErrorState title={productError}><Button variant="secondary" onClick={() => productService.get(productId).then(setProduct).catch((error: unknown) => setProductError(message(error)))}>Reintentar</Button></ErrorState>}
      {!product && !productError && <LoadingState title="Cargando producto" description="Abriendo sus variantes comerciales…" />}
      {!product && productError && <EmptyState title="No se pudo abrir el producto" description="Regresa al catálogo de productos." />}
      {product && <>
        <header className="product-context-heading">
          <div>
            <Link className="back-to-products" to="/catalog/products">← Productos</Link>
            <p className="section-kicker">VARIANTES DE</p>
            <h2>{product.name}</h2>
            <p>Presentaciones comerciales vinculadas a este producto base.</p>
          </div>
          <div className="product-heading-actions"><Badge tone={product.active ? 'success' : 'neutral'}>{product.active ? 'Producto activo' : 'Producto inactivo'}</Badge></div>
        </header>
        <ProductContextTabs productId={product.id} />
        {!product.active && <p className="variant-product-warning" role="note">Este producto está inactivo. No se pueden crear variantes ni activar variantes existentes.</p>}
        <section className="variant-toolbar" aria-label="Buscar y filtrar variantes">
          <Input label="Buscar por SKU" name="variant-sku-search" type="search" placeholder="Ej. HUI-250-MOL"
            value={sku} onChange={(event) => { setSku(event.target.value); setPage(0); }} />
          <Select label="Estado" name="variant-status-filter" options={activeOptions} value={activeFilter}
            onChange={(event) => { setActiveFilter(event.target.value as typeof activeFilter); setPage(0); }} />
          <div className="variant-toolbar-action">
            <Button disabled={!product.active} title={!product.active ? 'Activa primero el producto base.' : undefined}
              onClick={() => setDialog({ mode: 'create' })}><span className="button-plus" aria-hidden="true">+</span> Nueva variante</Button>
          </div>
        </section>
        <div className="products-view-options">
          <label className="sort-control"><span>Ordenar por</span>
            <select value={sort} onChange={(event) => { setSort(event.target.value as SortField); setPage(0); }}>
              {sortOptions.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
            </select>
            <button type="button" className="sort-direction" aria-label={direction === 'asc' ? 'Orden ascendente' : 'Orden descendente'}
              onClick={() => { setDirection((value) => value === 'asc' ? 'desc' : 'asc'); setPage(0); }}>{direction === 'asc' ? '↑' : '↓'}</button>
          </label>
          <p className="products-count" aria-live="polite">{countText}</p>
        </div>
        {pageError && <ErrorState title={pageError}><Button variant="secondary" onClick={() => void loadVariants()}>Reintentar</Button></ErrorState>}
        <Card className="products-card">
          {loading ? <LoadingState title="Cargando variantes" description="Consultando las presentaciones del producto…" className="products-feedback" />
            : pageError && rows.length === 0 ? <EmptyState title="No se pudo consultar el listado" description="Comprueba la conexión local e inténtalo de nuevo." className="products-feedback" />
                : (pageData?.totalElements ?? 0) === 0 ? <EmptyState title={debouncedSku || activeFilter !== 'ALL' ? 'No hay variantes que coincidan' : 'Aún no hay variantes'} description={debouncedSku || activeFilter !== 'ALL' ? 'Prueba con otro SKU o cambia el filtro de estado.' : 'Registra una presentación comercial para este producto.'} className="products-feedback" />
                : <div className="table-scroll"><table className="data-table variants-table">
                  <thead><tr><th>SKU</th><th>Presentación</th><th>Molienda</th><th>Precio</th><th>Stock mínimo</th><th>Estado</th><th className="actions-heading">Acciones</th></tr></thead>
                  <tbody>{rows.map((variant) => <tr key={variant.id}>
                    <td className="category-name-cell">{variant.sku}</td>
                    <td>{variant.presentationGrams} g</td>
                    <td>{variant.grindMode === 'GROUND' ? 'Molido' : 'En grano'}</td>
                    <td className="variant-price">{money.format(variant.priceCop)}</td>
                    <td>{variant.minimumStock}</td>
                    <td><Badge tone={variant.active ? 'success' : 'neutral'}>{variant.active ? 'Activa' : 'Inactiva'}</Badge></td>
                    <td><div className="row-actions">
                      <Button variant="quiet" disabled={loadingEditId === variant.id} onClick={() => void editVariant(variant)}>
                        {loadingEditId === variant.id ? 'Cargando…' : 'Editar'}
                      </Button>
                      {variant.active
                        ? <Button variant="quiet" onClick={() => setDialog({ mode: 'deactivate', variant })}>Desactivar</Button>
                        : <Button variant="quiet" disabled={!product.active} title={!product.active ? 'No se puede activar mientras el producto esté inactivo.' : undefined}
                            onClick={() => void activateVariant(variant)}>Activar</Button>}
                    </div></td>
                  </tr>)}</tbody>
                </table></div>}
        </Card>
        <footer className="products-pagination" aria-label="Paginación de variantes">
          <label className="page-size-control"><span>Filas por página</span><select value={size} onChange={(event) => { setSize(Number(event.target.value)); setPage(0); }}>
            {PAGE_SIZES.map((item) => <option key={item} value={item}>{item}</option>)}
          </select></label>
          <div className="pagination-controls"><span>{totalPages ? `Página ${page + 1} de ${totalPages}` : 'No hay páginas'}</span>
            <Button variant="secondary" disabled={loading || page === 0} aria-label="Página anterior" title="Página anterior"
              onClick={() => setPage((value) => Math.max(0, value - 1))}>←</Button>
            <Button variant="secondary" disabled={loading || totalPages === 0 || pageData?.last} aria-label="Página siguiente" title="Página siguiente"
              onClick={() => setPage((value) => value + 1)}>→</Button>
          </div>
        </footer>
      </>}

      {dialog && dialog.mode !== 'deactivate' && <VariantFormDialog key={dialog.mode === 'edit' ? dialog.variant.id : 'new-variant'}
        variant={dialog.mode === 'edit' ? dialog.variant : undefined} saving={saving} onClose={() => setDialog(null)} onSave={saveVariant} />}
      {dialog?.mode === 'deactivate' && <Dialog size="small" title="Desactivar variante" description={`¿Quieres desactivar “${dialog.variant.sku}”?`}
        onClose={saving ? () => undefined : () => setDialog(null)}>
        <div className="confirm-dialog-content"><p>La variante dejará de estar activa, pero su registro se conservará para proteger el historial.</p>
          <div className="dialog-actions"><Button variant="quiet" disabled={saving} onClick={() => setDialog(null)}>Cancelar</Button>
            <Button variant="danger" disabled={saving} onClick={() => void deactivateVariant()}>{saving ? 'Desactivando…' : 'Desactivar variante'}</Button></div>
        </div>
      </Dialog>}
      {toast && <Toast message={toast} onDismiss={() => setToast(undefined)} />}
    </div>
  );
}
