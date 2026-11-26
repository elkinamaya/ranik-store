const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('ranik', Object.freeze({
  ping: () => ipcRenderer.invoke('ranik:ping'),
}));
