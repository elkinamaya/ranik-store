export interface Customer {
  id: string;
  name: string;
  phoneDisplay: string;
  email: string | null;
  notes: string | null;
  address: string | null;
  city: string | null;
  neighborhood: string | null;
  active: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface CustomerInput {
  name: string;
  phone: string;
  email: string | null;
  notes: string | null;
  address: string | null;
  city: string | null;
  neighborhood: string | null;
}

export interface CustomerPage {
  content: Customer[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export type CustomerStatusFilter = 'ALL' | 'ACTIVE' | 'INACTIVE';

export interface CustomerListQuery {
  search?: string;
  active?: boolean;
  page: number;
  size: number;
}
