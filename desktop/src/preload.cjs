const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('ranik', Object.freeze({
  ping: () => ipcRenderer.invoke('ranik:ping'),
  exportReportCsv: (fileName, csv) => ipcRenderer.invoke('ranik:export-report-csv', { fileName, csv }),
  exportDocumentPdf: (type, id) => ipcRenderer.invoke('ranik:export-document-pdf', { type, id }),
  selectStoreLogo: () => ipcRenderer.invoke('ranik:select-store-logo'),
  getStoreLogo: () => ipcRenderer.invoke('ranik:get-store-logo'),
  exportEncryptedBackup: (password) => ipcRenderer.invoke('ranik:export-encrypted-backup', password),
  selectBackupForRestore: () => ipcRenderer.invoke('ranik:select-backup-for-restore'),
  restoreBackup: (request) => ipcRenderer.invoke('ranik:restore-backup', request),
  api: Object.freeze({
    request: (request) => ipcRenderer.invoke('ranik:api-request', request),
  }),
}));
