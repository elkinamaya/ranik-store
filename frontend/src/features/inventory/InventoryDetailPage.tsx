import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ApiError } from '../../api/ApiError';
import { Badge } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { Card } from '../../components/ui/Card';
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/Feedback';
import { Toast } from '../../components/ui/Toast';
import { inventoryService } from './inventoryService';
import { InventoryMovementFormDialog } from './InventoryMovementFormDialog';
import type { InventoryItem, InventoryMovement, InventoryMovementInput, InventoryMovementType, InventoryMovementsPage } from './inventoryTypes';

const PAGE_SIZES = [10, 20, 50];
const numberFormat = new Intl.NumberFormat('es-CO');
const dateTimeFormat = new Intl.DateTimeFormat('es-CO', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: 'America/Bogota',
});

const movementLabels: Record<InventoryMovementType, string> = {
  RECEIPT: 'Entrada',
  ADJUSTMENT_IN: 'Ajuste positivo',
  ADJUSTMENT_OUT: 'Ajuste negativo',
  DAMAGE_OUT: 'Salida por daño',
};

function errorMessage(error: unknown) {
  return error instanceof ApiError ? error.message : 'No fue posible consultar el inventario.';
}

function stockStatus(item: InventoryItem): { label: string; tone: 'error' | 'warning' | 'success' } {
  if (item.quantityAvailable === 0) return { label: 'Agotado', tone: 'error' };
  if (item.quantityAvailable <= item.minimumStock) return { label: 'Stock bajo', tone: 'warning' };
  return { label: 'Suficiente', tone: 'success' };
}

function formatDate(value: string) {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '—' : dateTimeFormat.format(date);
}

function movementSign(type: InventoryMovementType) {
  return type === 'ADJUSTMENT_OUT' || type === 'DAMAGE_OUT' ? '−' : '+';
}

function movementDetails(movement: InventoryMovement) {
  const reference = [movement.referenceType, movement.referenceId].filter(Boolean).join(' · ');
  return [movement.notes, reference ? `Referencia: ${reference}` : undefined].filter(Boolean).join(' · ');
}

export function InventoryDetailPage() {
  const { variantId = '' } = useParams();
  const [inventory, setInventory] = useState<InventoryItem>();
  const [movementsPage, setMovementsPage] = useState<InventoryMovementsPage>();
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string>();
  const [showMovementForm, setShowMovementForm] = useState(false);
  const [toast, setToast] = useState<string>();
  const [reloadKey, setReloadKey] = useState(0);
  const requestSequence = useRef(0);

  const loadInventory = useCallback(async () => {
    const sequence = ++requestSequence.current;
    setLoading(true);
    setError(undefined);
    try {
      const [loadedInventory, loadedMovements] = await Promise.all([
        inventoryService.get(variantId),
        inventoryService.movements(variantId, { page, size }),
      ]);
      if (sequence !== requestSequence.current) return;
      if (loadedMovements.totalPages > 0 && page >= loadedMovements.totalPages) {
        setPage(loadedMovements.totalPages - 1);
        return;
      }
      setInventory(loadedInventory);
      setMovementsPage(loadedMovements);
    } catch (cause) {
      if (sequence === requestSequence.current) {
        setInventory(undefined);
        setError(errorMessage(cause));
      }
    } finally {
      if (sequence === requestSequence.current) setLoading(false);
    }
  }, [page, reloadKey, size, variantId]);

  useEffect(() => {
    void loadInventory();
    return () => { requestSequence.current += 1; };
  }, [loadInventory]);

  async function saveMovement(movement: InventoryMovementInput) {
    await inventoryService.recordMovement(variantId, movement);
    setToast(movement.type === 'RECEIPT'
      ? 'Entrada de existencias registrada.'
      : 'Movimiento de inventario registrado.');
    setPage(0);
    setReloadKey((key) => key + 1);
  }

  const movements = movementsPage?.content ?? [];
  const totalPages = movementsPage?.totalPages ?? 0;

  return (
    <div className="inventory-detail-page">
      {error && (
        <ErrorState title={error} className="products-error">
          <Button type="button" variant="secondary" onClick={() => void loadInventory()}>Reintentar</Button>
        </ErrorState>
      )}
      {loading && !inventory ? (
        <LoadingState title="Cargando inventario" description="Consultando la variante y sus movimientos…" />
      ) : !inventory ? (
        <EmptyState title="No se pudo abrir el inventario" description="Regresa al listado e inténtalo de nuevo." />
      ) : (
        <>
          <header className="product-context-heading">
            <div>
              <Link className="back-to-products" to="/inventory">← Inventario</Link>
              <p className="section-kicker">EXISTENCIAS DE VARIANTE</p>
              <h2>{inventory.productName}</h2>
              <p>SKU {inventory.sku}</p>
            </div>
            <div className="product-heading-actions">
              <Badge tone={inventory.variantActive ? 'success' : 'neutral'}>
                {inventory.variantActive ? 'Activa en catálogo' : 'Inactiva en catálogo'}
              </Badge>
              <Badge tone={stockStatus(inventory).tone}>{stockStatus(inventory).label}</Badge>
              <Button type="button" onClick={() => setShowMovementForm(true)}>Agregar unidades o ajuste</Button>
            </div>
          </header>

          <Card className="product-detail-card">
            <h3>Resumen de existencias</h3>
            <dl className="product-details-grid inventory-summary">
              <div><dt>Producto</dt><dd>{inventory.productName}</dd></div>
              <div><dt>SKU</dt><dd>{inventory.sku}</dd></div>
              <div><dt>Existencias físicas</dt><dd>{numberFormat.format(inventory.quantityOnHand)} unidades</dd></div>
              <div><dt>Reservadas</dt><dd>{numberFormat.format(inventory.quantityReserved)} unidades</dd></div>
              <div><dt>Disponibles</dt><dd>{numberFormat.format(inventory.quantityAvailable)} unidades</dd></div>
              <div><dt>Stock mínimo</dt><dd>{numberFormat.format(inventory.minimumStock)} unidades</dd></div>
              <div><dt>Última actualización</dt><dd>{formatDate(inventory.updatedAt)}</dd></div>
            </dl>
            <p className="inventory-help">
              Disponibles = físicas − reservadas. El stock mínimo es un umbral de reposición; no establece
              existencias. El estado de catálogo (activa/inactiva) es independiente del estado del inventario.
            </p>
          </Card>

          <section className="inventory-history-section" aria-labelledby="inventory-history-title">
            <div className="inventory-history-heading">
              <div>
                <p className="section-kicker">TRAZABILIDAD</p>
                <h3 id="inventory-history-title">Movimientos</h3>
              </div>
              <p className="products-count" aria-live="polite">
                {loading ? 'Cargando movimientos…' : `${movementsPage?.totalElements ?? 0} movimientos`}
              </p>
            </div>
            {error && <ErrorState title={error} className="products-error" />}
            <Card className="products-card">
              {loading ? (
                <LoadingState title="Cargando movimientos" description="Consultando el historial…" className="products-feedback" />
              ) : movements.length === 0 ? (
                <EmptyState title="Aún no hay movimientos" description="Registra una entrada o un ajuste para iniciar el historial." className="products-feedback" />
              ) : (
                <div className="table-scroll">
                  <table className="data-table inventory-movements-table">
                    <thead>
                      <tr>
                        <th scope="col">Fecha y hora</th>
                        <th scope="col">Movimiento</th>
                        <th scope="col">Cantidad</th>
                        <th scope="col">Saldo resultante</th>
                        <th scope="col">Motivo / referencia</th>
                      </tr>
                    </thead>
                    <tbody>
                      {movements.map((movement) => (
                        <tr key={movement.id}>
                          <td className="category-date-cell">{formatDate(movement.occurredAt)}</td>
                          <td>{movementLabels[movement.type]}</td>
                          <td className="inventory-quantity">
                            {movementSign(movement.type)}{numberFormat.format(movement.quantity)}
                          </td>
                          <td>{numberFormat.format(movement.balanceAfter)}</td>
                          <td className="inventory-movement-reason">
                            <span>{movement.reason}</span>
                            {movementDetails(movement) && <small>{movementDetails(movement)}</small>}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </Card>

            <footer className="products-pagination" aria-label="Paginación de movimientos">
              <label className="page-size-control">
                <span>Movimientos por página</span>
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
                <Button type="button" variant="secondary" disabled={loading || totalPages === 0 || movementsPage?.last}
                  onClick={() => setPage((current) => current + 1)}>
                  <span aria-label="Página siguiente" title="Página siguiente">→</span>
                </Button>
              </div>
            </footer>
          </section>
        </>
      )}

      {showMovementForm && inventory && (
        <InventoryMovementFormDialog
          sku={inventory.sku}
          quantityOnHand={inventory.quantityOnHand}
          onClose={() => setShowMovementForm(false)}
          onSave={saveMovement}
        />
      )}
      {toast && <Toast message={toast} onDismiss={() => setToast(undefined)} />}
    </div>
  );
}
