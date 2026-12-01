export type StoreDateFormat = 'DD/MM/YYYY' | 'YYYY-MM-DD';

export interface StoreProfile {
  commercialName: string;
  phone: string | null;
  whatsapp: string | null;
  address: string | null;
  city: string | null;
  department: string | null;
  receiptDetails: string | null;
  currencyCode: 'COP';
  timezone: 'America/Bogota';
  dateFormat: StoreDateFormat;
  hasLogo: boolean;
  updatedAt: string;
}

export interface StoreProfileUpdate {
  commercialName: string;
  phone: string;
  whatsapp: string;
  address: string;
  city: string;
  department: string;
  receiptDetails: string;
  dateFormat: StoreDateFormat;
}
