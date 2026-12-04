import { useCallback, useEffect, useMemo, useState } from 'react';
import { ApiError } from '../../api/ApiError';
import { Badge } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { Card } from '../../components/ui/Card';
import { Dialog } from '../../components/ui/Dialog';
import { EmptyState, ErrorState, LoadingState } from '../../components/ui/Feedback';
import { Input } from '../../components/ui/Input';
import { Select } from '../../components/ui/Select';
import { Toast } from '../../components/ui/Toast';
import { CategoryFormDialog } from './CategoryFormDialog';
import { CatalogTabs } from './CatalogTabs';
import { categoryService } from './categoryService';
import type { Category, CategoryInput, CategoryStatusFilter } from './categoryTypes';

type CategoryDialog = { mode: 'create' } | { mode: 'edit'; category: Category } | { mode: 'status'; category: Category };
const PAGE_SIZES = [10, 20, 50, 100];

const statusOptions = [
  { value: 'ALL', label: 'Todos los estados' },
  { value: 'ACTIVE', label: 'Activas' },
  { value: 'INACTIVE', label: 'Inactivas' },
];

function readableError(error: unknown): string {
  if (error instanceof ApiError) return error.message;
  return 'No fue posible cargar los tipos de café. Intenta de nuevo.';
}

function formatDate(value: string): string {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return new Intl.DateTimeFormat('es-CO', { dateStyle: 'medium' }).format(date);
}

export function CategoriesPage() {
  const [categories, setCategories] = useState<Category[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string>();
  const [query, setQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState<CategoryStatusFilter>('ALL');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [dialog, setDialog] = useState<CategoryDialog | null>(null);
  const [saving, setSaving] = useState(false);
  const [changingStatus, setChangingStatus] = useState(false);
  const [loadingEditId, setLoadingEditId] = useState<string>();
  const [toast, setToast] = useState<string>();

  const loadCategories = useCallback(async () => {
    setLoading(true);
    setLoadError(undefined);
    try {
      const result = await categoryService.list();
      setCategories(result);
    } catch (error) {
      setLoadError(readableError(error));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { void loadCategories(); }, [loadCategories]);

  const filteredCategories = useMemo(() => {
    const normalizedQuery = query.trim().toLocaleLowerCase('es-CO');
    return categories.filter((category) => {
      const matchesName = !normalizedQuery || category.name.toLocaleLowerCase('es-CO').includes(normalizedQuery);
      const matchesStatus = statusFilter === 'ALL'
        || (statusFilter === 'ACTIVE' && category.active)
        || (statusFilter === 'INACTIVE' && !category.active);
      return matchesName && matchesStatus;
    });
  }, [categories, query, statusFilter]);
  const totalPages = Math.ceil(filteredCategories.length / size);
  const visibleCategories = filteredCategories.slice(page * size, (page + 1) * size);

  useEffect(() => {
    if (page >= totalPages && page !== 0) setPage(Math.max(0, totalPages - 1));
  }, [page, totalPages]);

  async function saveCategory(value: CategoryInput) {
    if (!dialog || dialog.mode === 'status') return;
    setSaving(true);
    try {
      if (dialog.mode === 'create') {
        await categoryService.create(value);
        setToast('Tipo de Café creado correctamente.');
      } else {
        await categoryService.update(dialog.category.id, value);
        setToast('Cambios guardados correctamente.');
      }
      setDialog(null);
      await loadCategories();
    } finally {
      setSaving(false);
    }
  }

  async function toggleStatus(category: Category) {
    if (category.active) {
      setDialog({ mode: 'status', category });
      return;
    }
    try {
      await categoryService.setActive(category.id, true);
      setToast('Tipo de Café activado.');
      await loadCategories();
    } catch (error) {
      setLoadError(readableError(error));
    }
  }

  async function openEdit(category: Category) {
    setLoadingEditId(category.id);
    try {
      const current = await categoryService.get(category.id);
      setDialog({ mode: 'edit', category: current });
    } catch (error) {
      setLoadError(readableError(error));
    } finally {
      setLoadingEditId(undefined);
    }
  }

  return (
    <div className="categories-page">
      <CatalogTabs />
      <section className="categories-toolbar" aria-label="Buscar y filtrar tipos de café">
        <Input
          label="Buscar"
          name="category-search"
          type="search"
          placeholder="Buscar por nombre…"
          value={query}
          onChange={(event) => { setQuery(event.target.value); setPage(0); }}
        />
        <Select
          label="Estado"
          name="category-status-filter"
          options={statusOptions}
          value={statusFilter}
          onChange={(event) => { setStatusFilter(event.target.value as CategoryStatusFilter); setPage(0); }}
        />
        <div className="categories-toolbar-action">
          <Button type="button" onClick={() => setDialog({ mode: 'create' })}>
            <span className="button-plus" aria-hidden="true">+</span> Nuevo Tipo de Café
          </Button>
        </div>
      </section>

      {loadError && (
        <ErrorState title={loadError} className="categories-error">
          <Button type="button" variant="secondary" onClick={() => void loadCategories()}>Reintentar</Button>
        </ErrorState>
      )}

      {!loadError && <p className="results-count" aria-live="polite">
        {loading ? 'Cargando tipos de café…' : `Mostrando ${visibleCategories.length} de ${filteredCategories.length} tipos de café`}
      </p>}

      <Card className="categories-card">
        {loading ? (
          <LoadingState title="Cargando tipos de café" description="Consultando los datos locales…" className="categories-feedback" />
        ) : loadError && categories.length === 0 ? (
          <EmptyState title="No se pudo consultar el listado" description="Comprueba la conexión local e inténtalo de nuevo." className="categories-feedback" />
        ) : categories.length === 0 ? (
          <EmptyState title="Aún no hay tipos de café" description="Crea el primero para comenzar a organizar el catálogo." className="categories-feedback" />
        ) : filteredCategories.length === 0 ? (
          <EmptyState title="No encontramos coincidencias" description="Prueba con otro nombre o cambia el filtro de estado." className="categories-feedback" />
        ) : (
          <div className="table-scroll">
            <table className="data-table">
              <thead><tr>
                <th scope="col">Nombre</th>
                <th scope="col">Descripción</th>
                <th scope="col">Estado</th>
                <th scope="col">Creada</th>
                <th scope="col" className="actions-heading">Acciones</th>
              </tr></thead>
              <tbody>
                {visibleCategories.map((category) => (
                  <tr key={category.id}>
                    <td className="category-name-cell">{category.name}</td>
                    <td className="category-description-cell">{category.description?.trim() || '—'}</td>
                    <td><Badge tone={category.active ? 'success' : 'neutral'}>{category.active ? 'Activa' : 'Inactiva'}</Badge></td>
                    <td className="category-date-cell">{formatDate(category.createdAt)}</td>
                    <td>
                      <div className="row-actions">
                        <Button type="button" variant="quiet" disabled={loadingEditId === category.id}
                          onClick={() => void openEdit(category)}>
                          {loadingEditId === category.id ? 'Cargando…' : 'Editar'}
                        </Button>
                        <Button type="button" variant="quiet" onClick={() => void toggleStatus(category)}>
                          {category.active ? 'Desactivar' : 'Activar'}
                        </Button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <footer className="products-pagination" aria-label="Paginación de tipos de café">
        <label className="page-size-control">
          <span>Filas por página</span>
          <select value={size} onChange={(event) => { setSize(Number(event.target.value)); setPage(0); }}>
            {PAGE_SIZES.map((pageSize) => <option key={pageSize} value={pageSize}>{pageSize}</option>)}
          </select>
        </label>
        <div className="pagination-controls">
          <span>{totalPages === 0 ? 'No hay páginas' : `Página ${page + 1} de ${totalPages}`}</span>
          <Button type="button" variant="secondary" disabled={loading || page <= 0}
            aria-label="Página anterior" title="Página anterior"
            onClick={() => setPage((current) => Math.max(0, current - 1))}>←</Button>
          <Button type="button" variant="secondary" disabled={loading || totalPages === 0 || page >= totalPages - 1}
            aria-label="Página siguiente" title="Página siguiente"
            onClick={() => setPage((current) => current + 1)}>→</Button>
        </div>
      </footer>

      <p className="category-footnote">Desactivar un Tipo de Café no cambia automáticamente el estado de sus productos.</p>

      {dialog?.mode !== 'status' && dialog && (
        <CategoryFormDialog
          key={dialog.mode === 'edit' ? dialog.category.id : 'new-category'}
          category={dialog.mode === 'edit' ? dialog.category : undefined}
          saving={saving}
          onClose={() => setDialog(null)}
          onSave={saveCategory}
        />
      )}

      {dialog?.mode === 'status' && (
        <Dialog
          title="Desactivar Tipo de Café"
          description={`¿Quieres desactivar “${dialog.category.name}”?`}
          onClose={changingStatus ? () => undefined : () => setDialog(null)}
          size="small"
        >
          <div className="confirm-dialog-content">
            <p>El Tipo de Café dejará de estar activo. Los productos asociados no cambiarán de estado automáticamente.</p>
            <div className="dialog-actions">
              <Button type="button" variant="quiet" disabled={changingStatus} onClick={() => setDialog(null)}>Cancelar</Button>
              <Button type="button" variant="danger" disabled={changingStatus} onClick={() => void deactivateCategory()}>
                {changingStatus ? 'Desactivando…' : 'Desactivar Tipo de Café'}
              </Button>
            </div>
          </div>
        </Dialog>
      )}

      {toast && <Toast message={toast} onDismiss={() => setToast(undefined)} />}
    </div>
  );

  async function deactivateCategory() {
    if (!dialog || dialog.mode !== 'status') return;
    setChangingStatus(true);
    try {
      await categoryService.setActive(dialog.category.id, false);
      setDialog(null);
      setToast('Tipo de Café desactivado.');
      await loadCategories();
    } catch (error) {
      setLoadError(readableError(error));
      setDialog(null);
    } finally {
      setChangingStatus(false);
    }
  }
}
