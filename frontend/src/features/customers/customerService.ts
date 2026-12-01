import { apiRequest } from '../../api/client';
import type { Customer, CustomerInput, CustomerListQuery, CustomerPage } from './customerTypes';

const CUSTOMER_PATH = '/api/customers';

export const customerService = {
  list(query: CustomerListQuery): Promise<CustomerPage> {
    const params = new URLSearchParams({
      page: String(query.page),
      size: String(query.size),
      sort: 'name',
      direction: 'asc',
    });
    if (query.search) params.set('search', query.search);
    if (query.active !== undefined) params.set('active', String(query.active));
    return apiRequest<CustomerPage>(`${CUSTOMER_PATH}?${params.toString()}`);
  },

  get(id: string): Promise<Customer> {
    return apiRequest<Customer>(`${CUSTOMER_PATH}/${encodeURIComponent(id)}`);
  },

  create(customer: CustomerInput): Promise<Customer> {
    return apiRequest<Customer>(CUSTOMER_PATH, 'POST', customer);
  },

  update(id: string, customer: CustomerInput): Promise<Customer> {
    return apiRequest<Customer>(`${CUSTOMER_PATH}/${encodeURIComponent(id)}`, 'PUT', customer);
  },

  setActive(id: string, active: boolean): Promise<Customer> {
    return apiRequest<Customer>(`${CUSTOMER_PATH}/${encodeURIComponent(id)}/status`, 'PATCH', { active });
  },
};
