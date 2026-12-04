import { apiRequest } from '../../api/client';

export interface BackupHistoryEntry {
  id: string;
  operation: 'LOCAL' | 'EXPORT' | 'RESTORE';
  triggerType: 'AUTOMATIC' | 'MANUAL';
  status: 'IN_PROGRESS' | 'SUCCESS' | 'FAILED' | 'EXPIRED';
  path: string | null;
  encrypted: boolean;
  checksum: string | null;
  schemaVersion: string;
  startedAt: string;
  completedAt: string | null;
  errorSummary: string | null;
}

export interface BackupHistoryPage {
  lastAutomatic: BackupHistoryEntry | null;
  history: BackupHistoryEntry[];
}

export function getBackupHistory() {
  return apiRequest<BackupHistoryPage>('/api/backups');
}

export function createLocalBackup() {
  return apiRequest<BackupHistoryEntry>('/api/backups/local', 'POST');
}
