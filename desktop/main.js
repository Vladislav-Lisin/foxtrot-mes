const { app, BrowserWindow, session, shell, ipcMain, Notification } = require("electron");
const { autoUpdater } = require("electron-updater");
const path = require("node:path");
const APP_URL = process.env.FOXTROT_DESKTOP_URL || "https://fox-trot.space";
let window;
function isAllowedUrl(value) { try { const url = new URL(value); return url.protocol === "https:" && (url.hostname === "fox-trot.space" || url.hostname.endsWith(".fox-trot.space")); } catch { return false; } }
function createWindow() {
  window = new BrowserWindow({ width: 1440, height: 920, minWidth: 960, minHeight: 640, backgroundColor: "#131519", show: false, webPreferences: { preload: path.join(__dirname, "preload.js"), contextIsolation: true, sandbox: true, nodeIntegration: false, spellcheck: true } });
  window.once("ready-to-show", () => window.show());
  window.webContents.setWindowOpenHandler(({ url }) => { if (isAllowedUrl(url)) return { action: "allow" }; void shell.openExternal(url); return { action: "deny" }; });
  window.webContents.on("will-navigate", (event, url) => { if (!isAllowedUrl(url)) { event.preventDefault(); void shell.openExternal(url); } });
  void window.loadURL(APP_URL);
}
app.whenReady().then(() => { session.defaultSession.setPermissionRequestHandler((_webContents, permission, callback) => callback(["media", "notifications"].includes(permission))); ipcMain.handle("foxtrot:check-for-updates", () => autoUpdater.checkForUpdates()); autoUpdater.on("update-downloaded", () => { if (Notification.isSupported()) new Notification({ title: "Foxtrot обновлён", body: "Перезапустите приложение, чтобы установить обновление." }).show(); }); createWindow(); if (app.isPackaged) void autoUpdater.checkForUpdates(); });
app.on("window-all-closed", () => { if (process.platform !== "darwin") app.quit(); });
app.on("activate", () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); });
