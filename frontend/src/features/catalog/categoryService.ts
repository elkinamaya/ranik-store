import { apiRequest } from '../../api/client';
import type { Category, CategoryInput } from './categoryTypes';

const CATEGORY_PATH = '/api/catalog/categories';

export const categoryService = {
  list(): Promise<Category[]> {
    return apiRequest<Category[]>(CATEGORY_PATH);
  },

  get(id: string): Promise<Category> {
    return apiRequest<Category>(`${CATEGORY_PATH}/${encodeURIComponent(id)}`);
  },

  create(category: CategoryInput): Promise<Category> {
    return apiRequest<Category>(CATEGORY_PATH, 'POST', category);
  },

  update(id: string, category: CategoryInput): Promise<Category> {
    return apiRequest<Category>(`${CATEGORY_PATH}/${encodeURIComponent(id)}`, 'PUT', category);
  },

  setActive(id: string, active: boolean): Promise<Category> {
    return apiRequest<Category>(`${CATEGORY_PATH}/${encodeURIComponent(id)}/status`, 'PATCH', { active });
  },
};
