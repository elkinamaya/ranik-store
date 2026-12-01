export interface Category {
  id: string;
  name: string;
  description: string | null;
  active: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface CategoryInput {
  name: string;
  description: string | null;
}

export type CategoryStatusFilter = 'ALL' | 'ACTIVE' | 'INACTIVE';
