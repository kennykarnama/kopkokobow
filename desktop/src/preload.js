'use strict';

const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('kopdsDesktop', {
  getDbConfig: () => ipcRenderer.invoke('config:get-db'),
  saveDbConfig: (jdbcUrl) => ipcRenderer.invoke('config:save-db', jdbcUrl),
  cancelSetup: () => ipcRenderer.invoke('app:cancel-setup'),
  retryStartup: () => ipcRenderer.invoke('app:retry-startup'),
  openLogsFolder: () => ipcRenderer.invoke('app:open-logs'),
  openSetupDb: () => ipcRenderer.invoke('app:open-setup-db'),
  getAboutInfo: () => ipcRenderer.invoke('about:get-info'),
  closeAbout: () => ipcRenderer.invoke('about:close'),
  copyText: (text) => ipcRenderer.invoke('about:copy-text', text),
  checkForUpdates: () => ipcRenderer.invoke('updater:check'),
  downloadUpdate: () => ipcRenderer.invoke('updater:download'),
  installUpdate: () => ipcRenderer.invoke('updater:install'),
  onStatusUpdate: (callback) => {
    if (typeof callback !== 'function') return () => {};
    const listener = (_event, message) => callback(message);
    ipcRenderer.on('splash:status', listener);
    return () => ipcRenderer.removeListener('splash:status', listener);
  },
  onBootError: (callback) => {
    if (typeof callback !== 'function') return () => {};
    const listener = (_event, payload) => callback(payload);
    ipcRenderer.on('splash:error', listener);
    return () => ipcRenderer.removeListener('splash:error', listener);
  },
  onUpdateStatus: (callback) => {
    if (typeof callback !== 'function') return () => {};
    const listener = (_event, state) => callback(state);
    ipcRenderer.on('updater:status', listener);
    return () => ipcRenderer.removeListener('updater:status', listener);
  },
});
