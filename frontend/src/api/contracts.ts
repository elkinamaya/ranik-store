export type ApiMethod = 'GET' | 'POST' | 'PUT' | 'PATCH';

export interface ApiRequest {
  path: string;
  method: ApiMethod;
  body?: unknown;
}

export interface ApiTransportResponse {
  status: number;
  body: string;
}

export interface PingResult {
  ok: boolean;
  message: string;
}

export interface CsvExportResult {
  saved: boolean;
}

export type PdfDocumentType = 'order' | 'payment' | 'delivery';

export interface PdfExportResult {
  saved: boolean;
}

export interface StoreLogoSelectionResult {
  uploaded: boolean;
}

export interface BackupExportResult {
  saved: boolean;
}

export interface BackupImportSelectionResult {
  selected: boolean;
  importId?: string;
  fileName?: string;
}

export interface BackupRestoreResult {
  restored: boolean;
  safetyBackupCreated?: boolean;
}

export interface RanikBridge {
  ping(): Promise<PingResult>;
  exportReportCsv(fileName: string, csv: string): Promise<CsvExportResult>;
  exportDocumentPdf(type: PdfDocumentType, id: string): Promise<PdfExportResult>;
  selectStoreLogo(): Promise<StoreLogoSelectionResult>;
  getStoreLogo(): Promise<string | null>;
  exportEncryptedBackup(password: string): Promise<BackupExportResult>;
  selectBackupForRestore(): Promise<BackupImportSelectionResult>;
  restoreBackup(request: { importId: string; password: string; fileName: string }): Promise<BackupRestoreResult>;
  api: {
    request(request: ApiRequest): Promise<ApiTransportResponse>;
  };
}
