export type GrindMode = 'GROUND' | 'WHOLE_BEAN';

export interface ProductVariant {
  id: string;
  productId: string;
  sku: string;
  presentationGrams: number;
  grindMode: GrindMode;
  priceCop: number;
  minimumStock: number;
  active: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface ProductVariantInput {
  sku: string;
  presentationGrams: number;
  grindMode: GrindMode;
  priceCop: number;
  minimumStock: number;
}

export interface ProductVariantPage {
  content: ProductVariant[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export interface ProductVariantListQuery {
  sku?: string;
  active?: boolean;
  page: number;
  size: number;
  sort: 'sku' | 'presentationGrams' | 'priceCop' | 'minimumStock' | 'active' | 'createdAt' | 'updatedAt';
  direction: 'asc' | 'desc';
}
