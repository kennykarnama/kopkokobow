'use strict';

const {
  app,
  BrowserWindow,
  Menu,
  Notification,
  Tray,
  clipboard,
  dialog,
  ipcMain,
  nativeImage,
  safeStorage,
  session,
  shell,
} = require('electron');
const fs = require('node:fs');
const http = require('node:http');
const https = require('node:https');
const path = require('node:path');

const { BackendManager } = require('./backend-manager');
const {
  defaultConfigDir,
  defaultConfigFile,
  hasConfiguredJdbcUrl,
  maskJdbcUrl,
  migratePlaintextJdbcUrlIfNeeded,
  readJdbcUrl,
  saveJdbcUrl,
} = require('./config-store');

const safeStorageAdapter = {
  isAvailable: () => {
    try {
      return Boolean(safeStorage && safeStorage.isEncryptionAvailable());
    } catch {
      return false;
    }
  },
  encryptString: (value) => safeStorage.encryptString(value),
  decryptString: (buffer) => safeStorage.decryptString(buffer),
};
const {
  isDevToolsAllowed,
  isBlockedDevToolsShortcut,
} = require('./security-policy');
const { UpdateManager } = require('./updater');

const APP_NAME = 'Koperasi DHS';
const ASSETS_DIR = path.resolve(__dirname, '..', 'assets');
const LOGO_ICON_PATH = path.join(ASSETS_DIR, 'koperasi-dhs-logo.png');
const TRAY_ICON_PATH = path.join(ASSETS_DIR, 'koperasi-dhs-tray.png');
const WINDOW_STATE_FILE = path.join(defaultConfigDir(), 'window-state.json');
const allowDevTools = isDevToolsAllowed({ isPackaged: app.isPackaged, env: process.env });

let mainWindow = null;
let splashWindow = null;
let setupWindow = null;
let aboutWindow = null;
let tray = null;
let isQuitting = false;
let shutdownDone = false;
let trayHintShown = false;
let backendStarted = false;
let setupOpenedFromApp = false;
let activeUrl = null;
let ipcRegistered = false;
let updateCheckScheduled = false;

const backendManager = new BackendManager({
  isPackaged: app.isPackaged,
  resourcesPath: process.resourcesPath,
  appRoot: path.resolve(__dirname, '..'),
  platform: process.platform,
  env: process.env,
  onStatus: (message) => sendSplashStatus(message),
});

function broadcastUpdateStatus(state) {
  if (aboutWindow && !aboutWindow.isDestroyed()) {
    aboutWindow.webContents.send('updater:status', state);
  }
}

const updateManager = new UpdateManager({
  appVersion: app.getVersion(),
  isPackaged: app.isPackaged,
  platform: process.platform,
  env: process.env,
  onStateChange: (state) => broadcastUpdateStatus(state),
  onUpdateAvailableNotify: async (state) => {
    const targetParent = mainWindow && !mainWindow.isDestroyed() ? mainWindow : undefined;
    const { response } = await dialog.showMessageBox(targetParent, {
      type: 'info',
      title: 'Pembaruan Koperasi DHS Tersedia',
      message: `Versi baru Koperasi DHS tersedia (v${state.latestVersion}).`,
      detail: state.releaseNotes
        ? `${state.releaseNotes}\n\nVersi saat ini: v${state.currentVersion}`
        : `Versi saat ini: v${state.currentVersion}`,
      buttons: ['Lihat & Unduh', 'Nanti'],
      defaultId: 0,
      cancelId: 1,
    });
    if (response === 0) {
      createAboutWindow();
    }
  },
  stopBackend: async () => {
    isQuitting = true;
    await backendManager.stop(5000);
  },
});

function fetchBackendBuildVersion(baseUrl) {
  if (!baseUrl) return Promise.resolve('-');
  return new Promise((resolve) => {
    let parsed;
    try {
      parsed = new URL('/actuator/info', baseUrl);
    } catch {
      resolve('-');
      return;
    }
    const client = parsed.protocol === 'https:' ? https : http;
    const req = client.get(parsed, { timeout: 1000 }, (res) => {
      if (res.statusCode !== 200) {
        res.resume();
        resolve('-');
        return;
      }
      let data = '';
      res.setEncoding('utf8');
      res.on('data', (chunk) => {
        data += chunk;
      });
      res.on('end', () => {
        try {
          const json = JSON.parse(data);
          const ver = json && json.build && json.build.version ? String(json.build.version) : '-';
          const time = json && json.build && json.build.time ? String(json.build.time) : '';
          resolve(time ? `${ver} (${time})` : ver);
        } catch {
          resolve('-');
        }
      });
    });
    req.once('timeout', () => {
      req.destroy();
      resolve('-');
    });
    req.once('error', () => resolve('-'));
  });
}

function loadWindowState() {
  const defaults = { width: 1360, height: 860, isMaximized: false };
  try {
    if (!fs.existsSync(WINDOW_STATE_FILE)) return defaults;
    const raw = JSON.parse(fs.readFileSync(WINDOW_STATE_FILE, 'utf8'));
    return {
      width: Number.isFinite(raw.width) && raw.width >= 900 ? raw.width : defaults.width,
      height: Number.isFinite(raw.height) && raw.height >= 600 ? raw.height : defaults.height,
      isMaximized: Boolean(raw.isMaximized),
    };
  } catch {
    return defaults;
  }
}

function saveWindowState(win) {
  if (!win || win.isDestroyed()) return;
  try {
    const isMaximized = win.isMaximized();
    const bounds = isMaximized ? win.getNormalBounds() : win.getBounds();
    fs.mkdirSync(path.dirname(WINDOW_STATE_FILE), { recursive: true });
    fs.writeFileSync(
      WINDOW_STATE_FILE,
      JSON.stringify({ width: bounds.width, height: bounds.height, isMaximized }, null, 2),
      'utf8'
    );
  } catch {
    // Non-critical
  }
}

function sendSplashStatus(message) {
  if (splashWindow && !splashWindow.isDestroyed()) {
    splashWindow.webContents.send('splash:status', message);
  }
}

function sendSplashError(title, detail) {
  if (splashWindow && !splashWindow.isDestroyed()) {
    splashWindow.show();
    splashWindow.focus();
    splashWindow.webContents.send('splash:error', { title, detail });
  }
}

function openFolderEnsure(folderPath) {
  try {
    fs.mkdirSync(folderPath, { recursive: true });
  } catch {
    // Ignore
  }
  return shell.openPath(folderPath);
}

function showActiveWindow() {
  if (setupWindow && !setupWindow.isDestroyed()) {
    setupWindow.show();
    setupWindow.focus();
    return;
  }
  if (mainWindow && !mainWindow.isDestroyed()) {
    if (mainWindow.isMinimized()) {
      mainWindow.restore();
    }
    mainWindow.show();
    mainWindow.focus();
    return;
  }
  if (splashWindow && !splashWindow.isDestroyed()) {
    splashWindow.show();
    splashWindow.focus();
  }
}

function createSplashWindow() {
  if (splashWindow && !splashWindow.isDestroyed()) {
    splashWindow.show();
    splashWindow.focus();
    return splashWindow;
  }
  splashWindow = new BrowserWindow({
    width: 520,
    height: 470,
    resizable: false,
    minimizable: true,
    maximizable: false,
    fullscreenable: false,
    show: true,
    title: APP_NAME,
    icon: LOGO_ICON_PATH,
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      devTools: allowDevTools,
    },
  });
  splashWindow.setMenuBarVisibility(false);
  splashWindow.loadFile(path.join(__dirname, 'splash.html'));
  splashWindow.on('closed', () => {
    splashWindow = null;
  });
  return splashWindow;
}

function createAboutWindow() {
  if (aboutWindow && !aboutWindow.isDestroyed()) {
    aboutWindow.show();
    aboutWindow.focus();
    return aboutWindow;
  }
  const hasVisibleMain = mainWindow && !mainWindow.isDestroyed() && mainWindow.isVisible();
  aboutWindow = new BrowserWindow({
    width: 490,
    height: 550,
    resizable: false,
    minimizable: false,
    maximizable: false,
    fullscreenable: false,
    title: 'Tentang Koperasi DHS',
    icon: LOGO_ICON_PATH,
    parent: hasVisibleMain ? mainWindow : undefined,
    modal: Boolean(hasVisibleMain),
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      devTools: allowDevTools,
    },
  });
  aboutWindow.setMenuBarVisibility(false);
  aboutWindow.loadFile(path.join(__dirname, 'about.html'));
  aboutWindow.on('closed', () => {
    aboutWindow = null;
  });
  return aboutWindow;
}

function createSetupWindow(fromRunningApp = false) {
  setupOpenedFromApp = fromRunningApp;
  if (setupWindow && !setupWindow.isDestroyed()) {
    setupWindow.show();
    setupWindow.focus();
    return setupWindow;
  }
  setupWindow = new BrowserWindow({
    width: 560,
    height: 430,
    resizable: false,
    minimizable: false,
    maximizable: false,
    title: 'Pengaturan Database — Koperasi DHS',
    icon: LOGO_ICON_PATH,
    parent: fromRunningApp && mainWindow && !mainWindow.isDestroyed() ? mainWindow : undefined,
    modal: Boolean(fromRunningApp && mainWindow && !mainWindow.isDestroyed()),
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      devTools: allowDevTools,
    },
  });
  setupWindow.setMenuBarVisibility(false);
  setupWindow.loadFile(path.join(__dirname, 'setup-db.html'));
  setupWindow.on('closed', () => {
    setupWindow = null;
    if (!setupOpenedFromApp && !backendStarted && !isQuitting && !splashWindow) {
      isQuitting = true;
      app.quit();
    }
  });
  return setupWindow;
}

function createMainWindow(url) {
  if (mainWindow && !mainWindow.isDestroyed()) {
    mainWindow.loadURL(url);
    showActiveWindow();
    return mainWindow;
  }

  const state = loadWindowState();
  mainWindow = new BrowserWindow({
    width: state.width,
    height: state.height,
    minWidth: 960,
    minHeight: 620,
    show: false,
    title: 'Koperasi Dana Hidup Sejahtera (DHS)',
    icon: LOGO_ICON_PATH,
    webPreferences: {
      contextIsolation: true,
      nodeIntegration: false,
      devTools: allowDevTools,
    },
  });

  if (state.isMaximized) {
    mainWindow.maximize();
  }

  mainWindow.once('ready-to-show', () => {
    if (splashWindow && !splashWindow.isDestroyed()) {
      splashWindow.close();
    }
    mainWindow.show();
    mainWindow.focus();

    if (!updateCheckScheduled && (app.isPackaged || process.env.KOPDS_UPDATE_URL)) {
      updateCheckScheduled = true;
      const timer = setTimeout(() => {
        updateManager.checkForUpdates({ manual: false });
      }, 10_000);
      if (typeof timer.unref === 'function') timer.unref();
    }
  });

  // Per user preference: clicking window close (X) minimizes/hides to System Tray
  mainWindow.on('close', (event) => {
    saveWindowState(mainWindow);
    if (!isQuitting) {
      event.preventDefault();
      mainWindow.hide();
      if (!trayHintShown && Notification.isSupported()) {
        trayHintShown = true;
        try {
          new Notification({
            title: APP_NAME,
            body: 'Aplikasi tetap berjalan di System Tray. Klik kanan ikon Koperasi DHS untuk keluar sepenuhnya.',
          }).show();
        } catch {
          // Ignore notification errors on restricted environments
        }
      }
    }
  });

  mainWindow.on('closed', () => {
    mainWindow = null;
  });

  // Allow loopback popups (e.g., print preview) and open external links in default browser
  mainWindow.webContents.setWindowOpenHandler(({ url: targetUrl }) => {
    try {
      const parsed = new URL(targetUrl);
      const currentOrigin = activeUrl ? new URL(activeUrl).origin : '';
      if (parsed.origin === currentOrigin) {
        return {
          action: 'allow',
          overrideBrowserWindowOptions: {
            autoHideMenuBar: true,
            icon: LOGO_ICON_PATH,
            webPreferences: {
              contextIsolation: true,
              nodeIntegration: false,
              devTools: allowDevTools,
            },
          },
        };
      }
      if (parsed.protocol === 'https:' || parsed.protocol === 'http:') {
        shell.openExternal(targetUrl);
      }
    } catch {
      // Ignore malformed URLs
    }
    return { action: 'deny' };
  });

  mainWindow.loadURL(url);
  return mainWindow;
}

function createApplicationMenu() {
  const isMac = process.platform === 'darwin';
  const template = [
    ...(isMac
      ? [
          {
            label: APP_NAME,
            submenu: [
              { label: 'Tentang Koperasi DHS', click: () => createAboutWindow() },
              {
                label: 'Periksa Pembaruan...',
                click: () => {
                  createAboutWindow();
                  updateManager.checkForUpdates({ manual: true });
                },
              },
              { type: 'separator' },
              { label: 'Buka Koperasi DHS', click: () => showActiveWindow() },
              { type: 'separator' },
              { label: 'Sembunyikan', role: 'hide' },
              { type: 'separator' },
              {
                label: 'Keluar (Matikan Aplikasi)',
                accelerator: 'Cmd+Q',
                click: () => {
                  isQuitting = true;
                  app.quit();
                },
              },
            ],
          },
        ]
      : []),
    {
      label: 'Aplikasi',
      submenu: [
        { label: 'Ubah Konfigurasi Database...', click: () => createSetupWindow(true) },
        { label: 'Buka Folder Log', click: () => openFolderEnsure(path.join(defaultConfigDir(), 'logs')) },
        { label: 'Buka Folder Telemetri', click: () => openFolderEnsure(path.join(defaultConfigDir(), 'telemetry')) },
        { type: 'separator' },
        {
          label: 'Sembunyikan ke System Tray',
          click: () => {
            if (mainWindow && !mainWindow.isDestroyed()) {
              mainWindow.hide();
            }
          },
        },
        {
          label: 'Keluar (Matikan Aplikasi)',
          click: () => {
            isQuitting = true;
            app.quit();
          },
        },
      ],
    },
    {
      label: 'Edit',
      submenu: [
        { role: 'undo', label: 'Urungkan' },
        { role: 'redo', label: 'Ulangi' },
        { type: 'separator' },
        { role: 'cut', label: 'Potong' },
        { role: 'copy', label: 'Salin' },
        { role: 'paste', label: 'Tempel' },
        { role: 'selectAll', label: 'Pilih Semua' },
      ],
    },
    {
      label: 'Tampilan',
      submenu: [
        { role: 'reload', label: 'Muat Ulang' },
        { role: 'forceReload', label: 'Muat Ulang Paksa' },
        { type: 'separator' },
        { role: 'resetZoom', label: 'Ukuran Normal' },
        { role: 'zoomIn', label: 'Perbesar' },
        { role: 'zoomOut', label: 'Perkecil' },
        ...(allowDevTools
          ? [
              { type: 'separator' },
              { role: 'toggleDevTools', label: 'Alat Pengembang (DevTools)' },
            ]
          : []),
      ],
    },
    {
      label: 'Bantuan',
      submenu: [
        {
          label: 'Periksa Pembaruan...',
          click: () => {
            createAboutWindow();
            updateManager.checkForUpdates({ manual: true });
          },
        },
        { label: 'Buka Folder Log', click: () => openFolderEnsure(path.join(defaultConfigDir(), 'logs')) },
        { label: 'Buka Folder Telemetri', click: () => openFolderEnsure(path.join(defaultConfigDir(), 'telemetry')) },
        { type: 'separator' },
        { label: 'Tentang Koperasi DHS', click: () => createAboutWindow() },
      ],
    },
  ];
  Menu.setApplicationMenu(Menu.buildFromTemplate(template));
}

function createTray() {
  if (tray) return tray;
  let icon = nativeImage.createFromPath(TRAY_ICON_PATH);
  if (process.platform === 'darwin' && !icon.isEmpty()) {
    icon = icon.resize({ width: 18, height: 18 });
  }
  tray = new Tray(icon);
  tray.setToolTip('Koperasi Dana Hidup Sejahtera (DHS)');

  const contextMenu = Menu.buildFromTemplate([
    { label: 'Buka Koperasi DHS', click: () => showActiveWindow() },
    { type: 'separator' },
    { label: 'Ubah Konfigurasi Database...', click: () => createSetupWindow(true) },
    { label: 'Buka Folder Log', click: () => openFolderEnsure(path.join(defaultConfigDir(), 'logs')) },
    { label: 'Buka Folder Telemetri', click: () => openFolderEnsure(path.join(defaultConfigDir(), 'telemetry')) },
    { type: 'separator' },
    {
      label: 'Periksa Pembaruan...',
      click: () => {
        createAboutWindow();
        updateManager.checkForUpdates({ manual: true });
      },
    },
    { label: 'Tentang Koperasi DHS', click: () => createAboutWindow() },
    { type: 'separator' },
    {
      label: 'Keluar (Matikan Aplikasi)',
      click: () => {
        isQuitting = true;
        app.quit();
      },
    },
  ]);

  tray.setContextMenu(contextMenu);
  tray.on('click', () => {
    if (mainWindow && !mainWindow.isDestroyed() && mainWindow.isVisible()) {
      mainWindow.focus();
    } else {
      showActiveWindow();
    }
  });
  tray.on('double-click', () => showActiveWindow());
  return tray;
}

function configureDownloads() {
  session.defaultSession.on('will-download', (_event, item) => {
    const fileName = item.getFilename();
    const downloadsDir = app.getPath('downloads');
    const targetPath = path.join(downloadsDir, fileName);
    // Let Chromium handle save dialog if user prefers, or notify when saved cleanly
    item.once('done', (_e, state) => {
      if (state === 'completed' && Notification.isSupported()) {
        try {
          new Notification({
            title: 'Unduhan Selesai',
            body: `${fileName} tersimpan di ${item.getSavePath() || targetPath}`,
          }).show();
        } catch {
          // Ignore
        }
      }
    });
  });
}

async function bootBackendAndOpen() {
  createSplashWindow();
  sendSplashStatus('Memulai layanan backend Koperasi DHS...');
  try {
    const resolvedJdbcUrl = readJdbcUrl(defaultConfigFile(), safeStorageAdapter)
      || (process.env.JDBC_DATABASE_URL || '').trim();
    const extraEnv = resolvedJdbcUrl ? { JDBC_DATABASE_URL: resolvedJdbcUrl } : undefined;
    const url = await backendManager.start(extraEnv);
    activeUrl = url;
    backendStarted = true;
    sendSplashStatus('Membuka antarmuka Koperasi DHS...');
    createMainWindow(url);
  } catch (err) {
    backendStarted = false;
    sendSplashError(
      'Gagal Memulai Backend Koperasi DHS',
      err && err.message ? err.message : String(err)
    );
  }
}

async function restartBackendWithNewConfig() {
  if (mainWindow && !mainWindow.isDestroyed()) {
    mainWindow.hide();
  }
  createSplashWindow();
  sendSplashStatus('Memulai ulang layanan dengan konfigurasi database baru...');
  await backendManager.stop(5000);
  await bootBackendAndOpen();
}

function registerIpcHandlers() {
  if (ipcRegistered) return;
  ipcRegistered = true;

  ipcMain.handle('config:get-db', () => {
    const filePath = defaultConfigFile();
    const current = readJdbcUrl(filePath, safeStorageAdapter) || (process.env.JDBC_DATABASE_URL || '').trim();
    return {
      configPath: filePath,
      maskedUrl: maskJdbcUrl(current),
      hasConfig: Boolean(current),
    };
  });

  ipcMain.handle('config:save-db', async (_event, jdbcUrl) => {
    try {
      saveJdbcUrl(jdbcUrl, defaultConfigFile(), safeStorageAdapter);
      const wasFromApp = setupOpenedFromApp;
      if (setupWindow && !setupWindow.isDestroyed()) {
        setupOpenedFromApp = true; // prevent closed listener from quitting app
        setupWindow.close();
      }
      if (wasFromApp && backendStarted) {
        await restartBackendWithNewConfig();
      } else {
        await bootBackendAndOpen();
      }
      return { ok: true };
    } catch (err) {
      return { ok: false, error: err && err.message ? err.message : String(err) };
    }
  });

  ipcMain.handle('app:cancel-setup', () => {
    const wasFromApp = setupOpenedFromApp;
    if (setupWindow && !setupWindow.isDestroyed()) {
      setupWindow.close();
    }
    if (!wasFromApp && !backendStarted) {
      isQuitting = true;
      app.quit();
    }
  });

  ipcMain.handle('app:retry-startup', async () => {
    await backendManager.stop(3000);
    await bootBackendAndOpen();
  });

  ipcMain.handle('app:open-logs', () => openFolderEnsure(path.join(defaultConfigDir(), 'logs')));
  ipcMain.handle('app:open-setup-db', () => createSetupWindow(false));

  ipcMain.handle('about:get-info', async () => {
    const filePath = defaultConfigFile();
    const current = readJdbcUrl(filePath, safeStorageAdapter) || (process.env.JDBC_DATABASE_URL || '').trim();
    const backendVersion = await fetchBackendBuildVersion(activeUrl);
    return {
      appName: APP_NAME,
      appVersion: app.getVersion(),
      backendVersion,
      electronVersion: process.versions.electron || '-',
      chromeVersion: process.versions.chrome || '-',
      nodeVersion: process.versions.node || '-',
      platform: process.platform,
      arch: process.arch,
      isPackaged: app.isPackaged,
      maskedDbUrl: maskJdbcUrl(current),
      updateUrl: updateManager.updateUrl,
      updateState: updateManager.getState(),
    };
  });

  ipcMain.handle('about:close', () => {
    if (aboutWindow && !aboutWindow.isDestroyed()) {
      aboutWindow.close();
    }
  });

  ipcMain.handle('about:copy-text', (_event, text) => {
    clipboard.writeText(String(text || ''));
    return { ok: true };
  });

  ipcMain.handle('updater:check', () => updateManager.checkForUpdates({ manual: true }));

  ipcMain.handle('updater:download', async () => {
    const res = await updateManager.downloadUpdate();
    if (res && res.ok && res.openUrl) {
      await shell.openExternal(res.openUrl);
    }
    return res;
  });

  ipcMain.handle('updater:install', () => updateManager.installUpdate());
}

function attachDevToolsLockdown() {
  if (allowDevTools) {
    return;
  }
  app.on('web-contents-created', (_event, contents) => {
    contents.on('before-input-event', (event, input) => {
      if (isBlockedDevToolsShortcut(input, process.platform)) {
        event.preventDefault();
      }
    });
    contents.on('devtools-opened', () => {
      contents.closeDevTools();
    });
    // Suppress default right-click Inspect Element while keeping Cut/Copy/Paste on editable fields/selection
    contents.on('context-menu', (event, params) => {
      event.preventDefault();
      const items = [];
      if (params.isEditable) {
        items.push(
          { role: 'cut', label: 'Potong', enabled: params.editFlags.canCut },
          { role: 'copy', label: 'Salin', enabled: params.editFlags.canCopy },
          { role: 'paste', label: 'Tempel', enabled: params.editFlags.canPaste },
          { type: 'separator' },
          { role: 'selectAll', label: 'Pilih Semua' }
        );
      } else if (params.selectionText && params.selectionText.trim().length > 0) {
        items.push({ role: 'copy', label: 'Salin' });
      }
      if (items.length > 0) {
        Menu.buildFromTemplate(items).popup();
      }
    });
  });
}

attachDevToolsLockdown();

const gotSingleInstanceLock = app.requestSingleInstanceLock();
if (!gotSingleInstanceLock) {
  app.quit();
} else {
  app.on('second-instance', () => {
    showActiveWindow();
  });

  app.whenReady().then(async () => {
    app.setName(APP_NAME);
    if (process.platform === 'darwin' && app.dock) {
      const dockIcon = nativeImage.createFromPath(LOGO_ICON_PATH);
      if (!dockIcon.isEmpty()) {
        app.dock.setIcon(dockIcon);
      }
    }
    registerIpcHandlers();
    createApplicationMenu();
    createTray();
    configureDownloads();

    try {
      migratePlaintextJdbcUrlIfNeeded(defaultConfigFile(), safeStorageAdapter);
    } catch {
      // Non-fatal: keep reading plaintext fallback if OS keystore unavailable
    }

    const hasDevUrl = Boolean(process.env.KOPDS_DEV_URL && process.env.KOPDS_DEV_URL.trim());
    if (!hasDevUrl && !hasConfiguredJdbcUrl(defaultConfigFile(), process.env, safeStorageAdapter)) {
      createSetupWindow(false);
    } else {
      await bootBackendAndOpen();
    }
  });

  app.on('activate', () => {
    showActiveWindow();
  });

  // Keep Electron alive in the System Tray when all windows are hidden/closed unless quitting
  app.on('window-all-closed', () => {
    if (isQuitting) {
      app.quit();
    }
  });

  app.on('before-quit', (event) => {
    isQuitting = true;
    saveWindowState(mainWindow);
    if (shutdownDone) return;
    if (backendManager.child) {
      event.preventDefault();
      backendManager.stop(5000).finally(() => {
        shutdownDone = true;
        app.quit();
      });
    } else {
      shutdownDone = true;
    }
  });
}
