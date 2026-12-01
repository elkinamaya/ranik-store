import { apiRequest } from '../../api/client';
import type { ProductVariant, ProductVariantInput, ProductVariantListQuery, ProductVariantPage } from './variantTypes';

const VARIANT_PATH = '/api/catalog/variants';

export const variantService = {
  list(productId: string, query: ProductVariantListQuery): Promise<ProductVariantPage> {
    const parameters = new URLSearchParams({
      page: String(query.page), size: String(query.size), sort: query.sort, direction: query.direction,
    });
    if (query.sku) parameters.set('sku', query.sku);
    if (query.active !== undefined) parameters.set('active', String(query.active));
    return apiRequest<ProductVariantPage>(`/api/catalog/products/${encodeURIComponent(productId)}/variants?${parameters}`);
  },

  get(id: string): Promise<ProductVariant> {
    return apiRequest<ProductVariant>(`${VARIANT_PATH}/${encodeURIComponent(id)}`);
  },

  create(productId: string, value: ProductVariantInput): Promise<ProductVariant> {
    return apiRequest<ProductVariant>(`/api/catalog/products/${encodeURIComponent(productId)}/variants`, 'POST', value);
  },

  update(id: string, value: ProductVariantInput): Promise<ProductVariant> {
    return apiRequest<ProductVariant>(`${VARIANT_PATH}/${encodeURIComponent(id)}`, 'PUT', value);
  },

  setActive(id: string, active: boolean): Promise<ProductVariant> {
    return apiRequest<ProductVariant>(`${VARIANT_PATH}/${encodeURIComponent(id)}/status`, 'PATCH', { active });
  },
};
