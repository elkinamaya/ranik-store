import { apiRequest } from '../../api/client';
import type { ProductBase, ProductBaseInput, ProductListQuery, ProductPage } from './productTypes';

const PRODUCT_PATH = '/api/catalog/products';

export const productService = {
  list(query: ProductListQuery): Promise<ProductPage> {
    const parameters = new URLSearchParams({
      page: String(query.page),
      size: String(query.size),
      sort: query.sort,
      direction: query.direction,
    });
    if (query.name) parameters.set('name', query.name);
    if (query.categoryId) parameters.set('categoryId', query.categoryId);
    if (query.active !== undefined) parameters.set('active', String(query.active));
    return apiRequest<ProductPage>(`${PRODUCT_PATH}?${parameters.toString()}`);
  },

  get(id: string): Promise<ProductBase> {
    return apiRequest<ProductBase>(`${PRODUCT_PATH}/${encodeURIComponent(id)}`);
  },

  create(product: ProductBaseInput): Promise<ProductBase> {
    return apiRequest<ProductBase>(PRODUCT_PATH, 'POST', product);
  },

  update(id: string, product: ProductBaseInput): Promise<ProductBase> {
    return apiRequest<ProductBase>(`${PRODUCT_PATH}/${encodeURIComponent(id)}`, 'PUT', product);
  },

  setActive(id: string, active: boolean): Promise<ProductBase> {
    return apiRequest<ProductBase>(`${PRODUCT_PATH}/${encodeURIComponent(id)}/status`, 'PATCH', { active });
  },
};
