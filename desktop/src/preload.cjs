const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('ranik', Object.freeze({
  ping: () => ipcRenderer.invoke('ranik:ping'),
  exportReportCsv: (fileName, csv) => ipcRenderer.invoke('ranik:export-report-csv', { fileName, csv }),
  exportDocumentPdf: (type, id) => ipcRenderer.invoke('ranik:export-document-pdf', { type, id }),
  selectStoreLogo: () => ipcRenderer.invoke('ranik:select-store-logo'),
  getStoreLogo: () => ipcRenderer.invoke('ranik:get-store-logo'),
  api: Object.freeze({
    request: (request) => ipcRenderer.invoke('ranik:api-request', request),
  }),
}));
