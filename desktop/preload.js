const { contextBridge, ipcRenderer } = require("electron");
contextBridge.exposeInMainWorld("foxtrotDesktop", { checkForUpdates: () => ipcRenderer.invoke("foxtrot:check-for-updates"), platform: process.platform });
