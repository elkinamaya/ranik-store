export interface ProductBase {
  id: string;
  categoryId: string;
  name: string;
  description: string | null;
  origin: string | null;
  region: string | null;
  variety: string | null;
  process: string | null;
  flavorNotes: string | null;
  roastProfile: string | null;
  active: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface ProductBaseInput {
  categoryId: string;
  name: string;
  description: string | null;
  origin: string | null;
  region: string | null;
  variety: string | null;
  process: string | null;
  flavorNotes: string | null;
  roastProfile: string | null;
}

export interface ProductPage {
  content: ProductBase[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export type ProductActiveFilter = 'ALL' | 'ACTIVE' | 'INACTIVE';

export interface ProductListQuery {
  name?: string;
  categoryId?: string;
  active?: boolean;
  page: number;
  size: number;
  sort: 'name' | 'active' | 'createdAt' | 'updatedAt';
  direction: 'asc' | 'desc';
}
