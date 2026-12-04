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

export type AutomaticBackupTaskState =
  | 'PENDING'
  | 'SCHEDULED'
  | 'PERMISSION_ERROR'
  | 'CONFIGURATION_ERROR';

export interface AutomaticBackupTaskStatus {
  state: AutomaticBackupTaskState;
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

export interface LocalBackupRestoreResult {
  restored: boolean;
  safetyBackupCreated?: boolean;
}

export interface RanikBridge {
  ping(): Promise<PingResult>;
  retryStartup(): Promise<void>;
  openStartupDiagnostics(): Promise<void>;
  getAutomaticBackupTaskStatus(): Promise<AutomaticBackupTaskStatus>;
  exportReportCsv(fileName: string, csv: string): Promise<CsvExportResult>;
  exportDocumentPdf(type: PdfDocumentType, id: string): Promise<PdfExportResult>;
  selectStoreLogo(): Promise<StoreLogoSelectionResult>;
  getStoreLogo(): Promise<string | null>;
  exportEncryptedBackup(password: string): Promise<BackupExportResult>;
  selectBackupForRestore(): Promise<BackupImportSelectionResult>;
  restoreBackup(request: { importId: string; password: string; fileName: string }): Promise<BackupRestoreResult>;
  restoreLocalBackup(operationId: string): Promise<LocalBackupRestoreResult>;
  api: {
    request(request: ApiRequest): Promise<ApiTransportResponse>;
  };
}
