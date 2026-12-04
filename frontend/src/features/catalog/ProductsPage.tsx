import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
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
import { ProductFormDialog } from './ProductFormDialog';
import { categoryService } from './categoryService';
import { productService } from './productService';
import type { Category } from './categoryTypes';
import type { ProductActiveFilter, ProductBase, ProductBaseInput, ProductListQuery, ProductPage } from './productTypes';

type ProductDialog = { mode: 'create' } | { mode: 'edit'; product: ProductBase } | { mode: 'status'; product: ProductBase };
type ProductSort = ProductListQuery['sort'];

const PAGE_SIZES = [10, 20, 50, 100];
const activeOptions = [
  { value: 'ALL', label: 'Todos los estados' },
  { value: 'ACTIVE', label: 'Activos' },
  { value: 'INACTIVE', label: 'Inactivos' },
];
const sortOptions = [
  { value: 'name', label: 'Nombre' },
  { value: 'createdAt', label: 'Fecha de creación' },
  { value: 'updatedAt', label: 'Última actualización' },
];

function readableError(error: unknown): string {
  if (error instanceof ApiError) return error.message;
  return 'No fue posible cargar los productos. Intenta de nuevo.';
}

function formatDate(value: string): string {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return new Intl.DateTimeFormat('es-CO', { dateStyle: 'medium' }).format(date);
}

export function ProductsPage() {
  const [productsPage, setProductsPage] = useState<ProductPage>();
  const [categories, setCategories] = useState<Category[]>([]);
  const [categoriesError, setCategoriesError] = useState<string>();
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string>();
  const [search, setSearch] = useState('');
  const [debouncedSearch, setDebouncedSearch] = useState('');
  const [categoryId, setCategoryId] = useState('');
  const [activeFilter, setActiveFilter] = useState<ProductActiveFilter>('ALL');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [sort, setSort] = useState<ProductSort>('name');
  const [direction, setDirection] = useState<'asc' | 'desc'>('asc');
  const [dialog, setDialog] = useState<ProductDialog | null>(null);
  const [saving, setSaving] = useState(false);
  const [changingStatus, setChangingStatus] = useState(false);
  const [loadingEditId, setLoadingEditId] = useState<string>();
  const [toast, setToast] = useState<string>();
  const [reloadKey, setReloadKey] = useState(0);
  const requestSequence = useRef(0);

  useEffect(() => {
    const timeout = window.setTimeout(() => setDebouncedSearch(search.trim()), 300);
    return () => window.clearTimeout(timeout);
  }, [search]);

  useEffect(() => {
    let mounted = true;
    categoryService.list().then((loaded) => {
      if (mounted) setCategories(loaded);
    }).catch((error: unknown) => {
      if (mounted) setCategoriesError(readableError(error));
    });
    return () => { mounted = false; };
  }, []);

  const requestProducts = useCallback(async () => {
    const sequence = ++requestSequence.current;
    setLoading(true);
    setLoadError(undefined);
    const query: ProductListQuery = {
      ...(debouncedSearch ? { name: debouncedSearch } : {}),
      ...(categoryId ? { categoryId } : {}),
      ...(activeFilter === 'ALL' ? {} : { active: activeFilter === 'ACTIVE' }),
      page,
      size,
      sort,
      direction,
    };
    try {
      const result = await productService.list(query);
      if (sequence !== requestSequence.current) return;
      if (result.totalPages > 0 && page >= result.totalPages) {
        setPage(result.totalPages - 1);
        return;
      }
      setProductsPage(result);
    } catch (error) {
      if (sequence === requestSequence.current) setLoadError(readableError(error));
    } finally {
      if (sequence === requestSequence.current) setLoading(false);
    }
  }, [activeFilter, categoryId, debouncedSearch, direction, page, reloadKey, size, sort]);

  useEffect(() => {
    void requestProducts();
    return () => { requestSequence.current += 1; };
  }, [requestProducts]);

  const categoryNames = useMemo(() => new Map(categories.map((category) => [category.id, category.name])), [categories]);
  const categoryFilterOptions = useMemo(() => [
    { value: '', label: 'Todos los tipos de café' },
    ...categories.map((category) => ({
      value: category.id,
      label: `${category.name}${category.active ? '' : ' (inactiva)'}`,
    })),
  ], [categories]);

  async function saveProduct(value: ProductBaseInput) {
    if (!dialog || dialog.mode === 'status') return;
    setSaving(true);
    try {
      if (dialog.mode === 'create') {
        await productService.create(value);
        setToast('Producto creado correctamente.');
      } else {
        await productService.update(dialog.product.id, value);
        setToast('Cambios guardados correctamente.');
      }
      setDialog(null);
      setPage(0);
      setReloadKey((key) => key + 1);
    } finally {
      setSaving(false);
    }
  }

  async function openEdit(product: ProductBase) {
    setLoadingEditId(product.id);
    try {
      const current = await productService.get(product.id);
      setDialog({ mode: 'edit', product: current });
    } catch (error) {
      setLoadError(readableError(error));
    } finally {
      setLoadingEditId(undefined);
    }
  }

  async function toggleStatus(product: ProductBase) {
    if (product.active) {
      setDialog({ mode: 'status', product });
      return;
    }
    try {
      await productService.setActive(product.id, true);
      setToast('Producto activado.');
      setReloadKey((key) => key + 1);
    } catch (error) {
      setLoadError(readableError(error));
    }
  }

  async function deactivateProduct() {
    if (!dialog || dialog.mode !== 'status') return;
    setChangingStatus(true);
    try {
      await productService.setActive(dialog.product.id, false);
      setDialog(null);
      setToast('Producto desactivado. Sus variantes e historial se conservan.');
      setReloadKey((key) => key + 1);
    } catch (error) {
      setLoadError(readableError(error));
      setDialog(null);
    } finally {
      setChangingStatus(false);
    }
  }

  function resetToFirstPage() {
    setPage(0);
  }

  const productRows = productsPage?.content ?? [];
  const totalElements = productsPage?.totalElements ?? 0;
  const totalPages = productsPage?.totalPages ?? 0;

  return (
    <div className="products-page">
      <CatalogTabs />

      <section className="products-toolbar" aria-label="Buscar y filtrar productos">
        <Input label="Buscar por nombre" name="product-search" type="search" placeholder="Buscar productos…"
          value={search} onChange={(event) => { setSearch(event.target.value); resetToFirstPage(); }} />
        <Select label="Tipo de Café" name="product-category-filter" options={categoryFilterOptions} value={categoryId}
          onChange={(event) => { setCategoryId(event.target.value); resetToFirstPage(); }} />
        <Select label="Estado" name="product-status-filter" options={activeOptions} value={activeFilter}
          onChange={(event) => { setActiveFilter(event.target.value as ProductActiveFilter); resetToFirstPage(); }} />
        <div className="products-toolbar-action">
          <Button type="button" disabled={categories.filter((category) => category.active).length === 0}
            title={categoriesError ?? (categories.length === 0 ? 'Crea primero un Tipo de Café activo.' : undefined)}
            onClick={() => setDialog({ mode: 'create' })}>
            <span className="button-plus" aria-hidden="true">+</span> Nuevo producto
          </Button>
        </div>
      </section>

      <div className="products-view-options">
        <label className="sort-control">
          <span>Ordenar por</span>
          <select value={sort} onChange={(event) => { setSort(event.target.value as ProductSort); resetToFirstPage(); }}>
            {sortOptions.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
          </select>
          <button type="button" className="sort-direction" aria-label={direction === 'asc' ? 'Orden ascendente' : 'Orden descendente'}
            title={direction === 'asc' ? 'Ascendente' : 'Descendente'}
            onClick={() => { setDirection((current) => current === 'asc' ? 'desc' : 'asc'); resetToFirstPage(); }}>
            {direction === 'asc' ? '↑' : '↓'}
          </button>
        </label>
        <p className="products-count" aria-live="polite">
          {loading ? 'Cargando productos…' : loadError ? 'Listado no disponible' : `Mostrando ${productRows.length} de ${totalElements} productos`}
        </p>
      </div>

      {categoriesError && <ErrorState title={`No se pudieron consultar los tipos de café: ${categoriesError}`} className="products-error" />}
      {loadError && <ErrorState title={loadError} className="products-error">
        <Button type="button" variant="secondary" onClick={() => void requestProducts()}>Reintentar</Button>
      </ErrorState>}

      <Card className="products-card">
        {loading ? (
          <LoadingState title="Cargando productos" description="Consultando el catálogo local…" className="products-feedback" />
        ) : loadError && productRows.length === 0 ? (
          <EmptyState title="No se pudo consultar el listado" description="Comprueba la conexión local e inténtalo de nuevo." className="products-feedback" />
        ) : totalElements === 0 ? (
          <EmptyState title="Aún no hay productos" description="Crea el primer producto base para comenzar el catálogo." className="products-feedback" />
        ) : productRows.length === 0 ? (
          <EmptyState title="Esta página no tiene productos" description="Vuelve a la página anterior o ajusta los filtros." className="products-feedback" />
        ) : (
          <div className="table-scroll">
            <table className="data-table products-table">
              <thead><tr>
                <th scope="col">Producto</th>
                <th scope="col">Tipo de Café</th>
                <th scope="col">Estado</th>
                <th scope="col">Creado</th>
                <th scope="col" className="actions-heading">Acciones</th>
              </tr></thead>
              <tbody>
                {productRows.map((product) => (
                  <tr key={product.id}>
                    <td className="category-name-cell">{product.name}</td>
                    <td className="product-category-cell">
                      {categoryNames.get(product.categoryId) ?? 'Tipo de Café no disponible'}
                      {categories.find((category) => category.id === product.categoryId && !category.active) &&
                        <span className="product-inactive-category">Inactiva</span>}
                    </td>
                    <td><Badge tone={product.active ? 'success' : 'neutral'}>{product.active ? 'Activo' : 'Inactivo'}</Badge></td>
                    <td className="category-date-cell">{formatDate(product.createdAt)}</td>
                    <td>
                      <div className="row-actions">
                        <Link className="button button-quiet" to={`/catalog/products/${encodeURIComponent(product.id)}`}>Ver</Link>
                        <Button type="button" variant="quiet" disabled={loadingEditId === product.id}
                          onClick={() => void openEdit(product)}>
                          {loadingEditId === product.id ? 'Cargando…' : 'Editar'}
                        </Button>
                        <Button type="button" variant="quiet" onClick={() => void toggleStatus(product)}>
                          {product.active ? 'Desactivar' : 'Activar'}
                        </Button>
                        <Link className="button button-quiet" to={`/catalog/products/${encodeURIComponent(product.id)}/variants`}>Variantes</Link>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <footer className="products-pagination" aria-label="Paginación de productos">
        <label className="page-size-control">
          <span>Filas por página</span>
          <select value={size} onChange={(event) => { setSize(Number(event.target.value)); resetToFirstPage(); }}>
            {PAGE_SIZES.map((pageSize) => <option key={pageSize} value={pageSize}>{pageSize}</option>)}
          </select>
        </label>
        <div className="pagination-controls">
          <span>{totalPages === 0 ? 'No hay páginas' : `Página ${page + 1} de ${totalPages}`}</span>
          <Button type="button" variant="secondary" disabled={loading || page <= 0} onClick={() => setPage((current) => Math.max(0, current - 1))}>
            <span aria-label="Página anterior" title="Página anterior">←</span>
          </Button>
          <Button type="button" variant="secondary" disabled={loading || totalPages === 0 || productsPage?.last} onClick={() => setPage((current) => current + 1)}>
            <span aria-label="Página siguiente" title="Página siguiente">→</span>
          </Button>
        </div>
      </footer>

      {dialog?.mode !== 'status' && dialog && (
        <ProductFormDialog
          key={dialog.mode === 'edit' ? dialog.product.id : 'new-product'}
          product={dialog.mode === 'edit' ? dialog.product : undefined}
          categories={categories}
          saving={saving}
          onClose={() => setDialog(null)}
          onSave={saveProduct}
        />
      )}

      {dialog?.mode === 'status' && (
        <Dialog title="Desactivar producto" description={`¿Quieres desactivar “${dialog.product.name}”?`}
          onClose={changingStatus ? () => undefined : () => setDialog(null)} size="small">
          <div className="confirm-dialog-content">
            <p>El producto dejará de estar activo. Sus variantes comerciales y su historial se conservarán.</p>
            <div className="dialog-actions">
              <Button type="button" variant="quiet" disabled={changingStatus} onClick={() => setDialog(null)}>Cancelar</Button>
              <Button type="button" variant="danger" disabled={changingStatus} onClick={() => void deactivateProduct()}>
                {changingStatus ? 'Desactivando…' : 'Desactivar producto'}
              </Button>
            </div>
          </div>
        </Dialog>
      )}

      {toast && <Toast message={toast} onDismiss={() => setToast(undefined)} />}
    </div>
  );
}
