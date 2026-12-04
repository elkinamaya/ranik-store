import { useCallback, useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiError } from '../../api/ApiError';
import { Badge } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { Card } from '../../components/ui/Card';
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/Feedback';
import { Input } from '../../components/ui/Input';
import { Toast } from '../../components/ui/Toast';
import { inventoryService } from './inventoryService';
import { InventoryMovementFormDialog } from './InventoryMovementFormDialog';
import type {
  InventoryItem,
  InventoryListQuery,
  InventoryMovementInput,
  InventoryPage as InventoryPageData,
} from './inventoryTypes';

const PAGE_SIZES = [10, 20, 50, 100];
const sortOptions: { value: InventoryListQuery['sort']; label: string }[] = [
  { value: 'sku', label: 'SKU' },
  { value: 'quantityOnHand', label: 'Existencias' },
  { value: 'updatedAt', label: 'Última actualización' },
];
const numberFormat = new Intl.NumberFormat('es-CO');

function errorMessage(error: unknown) {
  return error instanceof ApiError ? error.message : 'No fue posible consultar el inventario.';
}

function stockStatus(item: InventoryItem): { label: string; tone: 'error' | 'warning' | 'success' } {
  if (item.quantityAvailable === 0) return { label: 'Agotado', tone: 'error' };
  if (item.quantityAvailable <= item.minimumStock) return { label: 'Stock bajo', tone: 'warning' };
  return { label: 'Suficiente', tone: 'success' };
}

export function InventoryPage() {
  const [inventoryPage, setInventoryPage] = useState<InventoryPageData>();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string>();
  const [search, setSearch] = useState('');
  const [debouncedSearch, setDebouncedSearch] = useState('');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [sort, setSort] = useState<InventoryListQuery['sort']>('sku');
  const [direction, setDirection] = useState<'asc' | 'desc'>('asc');
  const [movementVariant, setMovementVariant] = useState<InventoryItem>();
  const [toast, setToast] = useState<string>();
  const requestSequence = useRef(0);

  useEffect(() => {
    const timer = window.setTimeout(() => setDebouncedSearch(search.trim()), 300);
    return () => window.clearTimeout(timer);
  }, [search]);

  const loadInventory = useCallback(async () => {
    const sequence = ++requestSequence.current;
    setLoading(true);
    setError(undefined);
    try {
      const result = await inventoryService.list({
        ...(debouncedSearch ? { search: debouncedSearch } : {}),
        page,
        size,
        sort,
        direction,
      });
      if (sequence !== requestSequence.current) return;
      if (result.totalPages > 0 && page >= result.totalPages) {
        setPage(result.totalPages - 1);
        return;
      }
      setInventoryPage(result);
    } catch (cause) {
      if (sequence === requestSequence.current) setError(errorMessage(cause));
    } finally {
      if (sequence === requestSequence.current) setLoading(false);
    }
  }, [debouncedSearch, direction, page, size, sort]);

  useEffect(() => {
    void loadInventory();
    return () => { requestSequence.current += 1; };
  }, [loadInventory]);

  async function saveMovement(movement: InventoryMovementInput) {
    if (!movementVariant) return;
    await inventoryService.recordMovement(movementVariant.variantId, movement);
    setToast(movement.type === 'RECEIPT'
      ? 'Entrada de existencias registrada.'
      : 'Movimiento de inventario registrado.');
    void loadInventory();
  }

  const rows = inventoryPage?.content ?? [];
  const totalPages = inventoryPage?.totalPages ?? 0;
  const totalElements = inventoryPage?.totalElements ?? 0;

  return (
    <div className="inventory-page">
      <section className="inventory-toolbar" aria-label="Buscar y ordenar inventario">
        <Input
          label="Buscar por producto o SKU"
          name="inventory-search"
          type="search"
          placeholder="Ej. Sierra Verde o CAF-250"
          maxLength={160}
          value={search}
          onChange={(event) => {
            setSearch(event.target.value);
            setPage(0);
          }}
        />
        <label className="sort-control">
          <span>Ordenar por</span>
          <select
            value={sort}
            onChange={(event) => {
              setSort(event.target.value as InventoryListQuery['sort']);
              setPage(0);
            }}
          >
            {sortOptions.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
          </select>
          <button
            type="button"
            className="sort-direction"
            aria-label={direction === 'asc' ? 'Orden ascendente' : 'Orden descendente'}
            title={direction === 'asc' ? 'Ascendente' : 'Descendente'}
            onClick={() => {
              setDirection((current) => current === 'asc' ? 'desc' : 'asc');
              setPage(0);
            }}
          >
            {direction === 'asc' ? '↑' : '↓'}
          </button>
        </label>
      </section>

      <p className="inventory-help">
        Activa o inactiva indica si la variante está habilitada en el catálogo. Agotado, bajo o suficiente describe
        las unidades disponibles. El stock mínimo es un umbral de reposición, no la cantidad inicial.
      </p>

      <div className="products-view-options">
        <p className="products-count" aria-live="polite">
          {loading ? 'Cargando inventario…' : error ? 'Inventario no disponible' : `Mostrando ${rows.length} de ${totalElements} variantes`}
        </p>
      </div>

      {error && (
        <ErrorState title={error} className="products-error">
          <Button type="button" variant="secondary" onClick={() => void loadInventory()}>Reintentar</Button>
        </ErrorState>
      )}

      <Card className="products-card">
        {loading ? (
          <LoadingState title="Cargando inventario" description="Consultando existencias locales…" className="products-feedback" />
        ) : error && rows.length === 0 ? (
          <EmptyState title="No se pudo consultar el inventario" description="Comprueba el servicio local e inténtalo de nuevo." className="products-feedback" />
        ) : totalElements === 0 ? (
          <EmptyState
            title={debouncedSearch ? 'No encontramos coincidencias' : 'Aún no hay variantes'}
            description={debouncedSearch
              ? 'Prueba con otro nombre de producto o SKU.'
              : 'Crea una variante en el catálogo y luego registra una entrada de existencias aquí.'}
            className="products-feedback"
          />
        ) : rows.length === 0 ? (
          <EmptyState title="Esta página no tiene variantes" description="Vuelve a la página anterior o ajusta la búsqueda." className="products-feedback" />
        ) : (
          <div className="table-scroll">
            <table className="data-table inventory-table">
              <thead>
                <tr>
                  <th scope="col">Producto</th>
                  <th scope="col">SKU</th>
                  <th scope="col">Físicas</th>
                  <th scope="col">Reservadas</th>
                  <th scope="col">Disponibles</th>
                  <th scope="col">Stock mínimo</th>
                  <th scope="col">Estado de variante</th>
                  <th scope="col">Estado de existencias</th>
                  <th scope="col" className="actions-heading">Acciones</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((item) => {
                  const status = stockStatus(item);
                  return (
                    <tr key={item.variantId}>
                      <td className="category-name-cell">{item.productName}</td>
                      <td>{item.sku}</td>
                      <td className="inventory-quantity">{numberFormat.format(item.quantityOnHand)}</td>
                      <td>{numberFormat.format(item.quantityReserved)}</td>
                      <td className="inventory-quantity">{numberFormat.format(item.quantityAvailable)}</td>
                      <td>{numberFormat.format(item.minimumStock)}</td>
                      <td><Badge tone={item.variantActive ? 'success' : 'neutral'}>
                        {item.variantActive ? 'Activa' : 'Inactiva'}
                      </Badge></td>
                      <td><Badge tone={status.tone}>{status.label}</Badge></td>
                      <td>
                        <div className="row-actions">
                          <Button type="button" variant="secondary" onClick={() => setMovementVariant(item)}>
                            Agregar unidades
                          </Button>
                          <Link
                            className="button button-quiet"
                            to={`/inventory/variants/${encodeURIComponent(item.variantId)}`}
                          >
                            Historial
                          </Link>
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <footer className="products-pagination" aria-label="Paginación del inventario">
        <label className="page-size-control">
          <span>Filas por página</span>
          <select value={size} onChange={(event) => { setSize(Number(event.target.value)); setPage(0); }}>
            {PAGE_SIZES.map((pageSize) => <option key={pageSize} value={pageSize}>{pageSize}</option>)}
          </select>
        </label>
        <div className="pagination-controls">
          <span>{totalPages === 0 ? 'No hay páginas' : `Página ${page + 1} de ${totalPages}`}</span>
          <Button type="button" variant="secondary" disabled={loading || page <= 0}
            onClick={() => setPage((current) => Math.max(0, current - 1))}>
            <span aria-label="Página anterior" title="Página anterior">←</span>
          </Button>
          <Button type="button" variant="secondary" disabled={loading || totalPages === 0 || inventoryPage?.last}
            onClick={() => setPage((current) => current + 1)}>
            <span aria-label="Página siguiente" title="Página siguiente">→</span>
          </Button>
        </div>
      </footer>
      {movementVariant && (
        <InventoryMovementFormDialog
          sku={movementVariant.sku}
          quantityOnHand={movementVariant.quantityOnHand}
          onClose={() => setMovementVariant(undefined)}
          onSave={saveMovement}
        />
      )}
      {toast && <Toast message={toast} onDismiss={() => setToast(undefined)} />}
    </div>
  );
}
