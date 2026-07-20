/*
 * Proceso principal de Electron: ventana única 1280×720 (apaisada 16:9), base
 * SQLite compartida
 * con la app Compose y handlers IPC. Equivalente de Main.kt + EscanerDesktop.kt
 * + la parte de StoreViewModel.kt que habla con el repositorio.
 */
'use strict';

const fs = require('fs');
const os = require('os');
const path = require('path');
const { app, BrowserWindow, ipcMain, shell } = require('electron');
const { openDatabase } = require('./database');
const { StoreRepository } = require('./repository');
const { writeDailySalesPdf } = require('./pdf');
const { dayBoundsAt } = require('../shared/dates');

// Mismo directorio de datos que la app Compose (EscanerDesktop.kt): ambas
// comparten la base escaner_ventas.db y la carpeta de reportes.
const appDataDir = path.join(
  os.homedir(),
  'Library',
  'Application Support',
  'EscanerDeVentas',
);
const databaseFile = path.join(appDataDir, 'escaner_ventas.db');
const shareDir = path.join(appDataDir, 'share');

let mainWindow = null;
let repository = null;

function currentDayBounds() {
  return dayBoundsAt(Date.now());
}

/** Equivalente de StoreViewModel.loadCurrentDailySales: siempre el día actual. */
function loadCurrentDailySales() {
  const bounds = currentDayBounds();
  return {
    date: bounds.date,
    sales: repository.getSalesBetween(bounds.startInclusive, bounds.endExclusive),
  };
}

function getState() {
  const daily = loadCurrentDailySales();
  return {
    date: daily.date,
    sales: daily.sales,
    rememberedProducts: repository.getRememberedProducts(),
  };
}

function broadcastStoreChanged() {
  if (mainWindow && !mainWindow.isDestroyed()) {
    mainWindow.webContents.send('store-changed');
  }
}

/**
 * Puerto del bucle de refresco de StoreViewModel: duerme hasta justo después de
 * medianoche (millisUntilNextDay + 50) y avisa al renderer para re-leer el día.
 */
function scheduleMidnightRefresh() {
  const bounds = currentDayBounds();
  const delay = Math.max(bounds.endExclusive - Date.now(), 1) + 50;
  const timer = setTimeout(() => {
    broadcastStoreChanged();
    scheduleMidnightRefresh();
  }, delay);
  if (typeof timer.unref === 'function') timer.unref();
}

function registerIpcHandlers() {
  ipcMain.handle('store:getState', () => getState());

  ipcMain.handle('store:saveManualSale', (_event, name, priceCents) => {
    try {
      repository.saveManualSale(name, priceCents);
    } catch {
      return { ok: false };
    }
    broadcastStoreChanged();
    return { ok: true };
  });

  ipcMain.handle('store:deleteSale', (_event, saleId) => {
    try {
      repository.deleteSale(saleId);
    } catch {
      return { ok: false };
    }
    broadcastStoreChanged();
    return { ok: true };
  });

  ipcMain.handle(
    'store:updateRememberedProduct',
    (_event, currentNormalizedName, newName, newPriceCents) => {
      try {
        repository.updateRememberedProduct(currentNormalizedName, newName, newPriceCents);
      } catch {
        return { ok: false };
      }
      broadcastStoreChanged();
      return { ok: true };
    },
  );

  ipcMain.handle('store:shareDailySalesPdf', async () => {
    const daily = loadCurrentDailySales();
    if (daily.sales.length === 0) return { ok: false, reason: 'empty' };

    let pdfPath;
    try {
      pdfPath = await writeDailySalesPdf(shareDir, daily.date, daily.sales);
    } catch {
      return { ok: false, reason: 'error' };
    }

    // Equivalente de revealDailySalesPdf (Desktop.browseFileDirectory): revela
    // el PDF en el Finder; si la plataforma falla, la UI muestra su mensaje.
    let revealed = true;
    try {
      shell.showItemInFolder(pdfPath);
    } catch {
      revealed = false;
    }
    return { ok: true, revealed };
  });
}

function createWindow() {
  mainWindow = new BrowserWindow({
    width: 1280,
    height: 720,
    title: 'Ventas del Día',
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
    },
  });
  mainWindow.on('closed', () => {
    mainWindow = null;
  });
  mainWindow.loadFile(path.join(__dirname, '..', 'renderer', 'index.html'));
}

async function main() {
  await app.whenReady();
  fs.mkdirSync(appDataDir, { recursive: true });
  const database = await openDatabase(databaseFile);
  repository = new StoreRepository(database);
  registerIpcHandlers();
  createWindow();
  scheduleMidnightRefresh();

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow();
  });
}

// Como en Compose (onCloseRequest = ::exitApplication): cerrar la ventana cierra la app.
app.on('window-all-closed', () => {
  app.quit();
});

main().catch((error) => {
  console.error('No se pudo iniciar la aplicación', error);
  app.quit();
});
