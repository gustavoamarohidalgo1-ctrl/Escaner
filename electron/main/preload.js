/*
 * Puente mínimo entre el renderer y el proceso principal. Toda la lógica de
 * base de datos y PDF vive en el main; aquí solo se exponen las operaciones.
 */
'use strict';

const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('tienda', {
  getState: () => ipcRenderer.invoke('store:getState'),
  saveManualSale: (name, priceCents) =>
    ipcRenderer.invoke('store:saveManualSale', name, priceCents),
  deleteSale: (saleId) => ipcRenderer.invoke('store:deleteSale', saleId),
  updateRememberedProduct: (currentNormalizedName, newName, newPriceCents) =>
    ipcRenderer.invoke(
      'store:updateRememberedProduct',
      currentNormalizedName,
      newName,
      newPriceCents,
    ),
  shareDailySalesPdf: () => ipcRenderer.invoke('store:shareDailySalesPdf'),
  // Reemplaza a los Flow de Kotlin: el main avisa tras cada mutación y al
  // cambiar de día; el renderer además vuelve a pedir el estado al enfocarse.
  onStoreChanged: (callback) => {
    const listener = () => callback();
    ipcRenderer.on('store-changed', listener);
    return () => ipcRenderer.removeListener('store-changed', listener);
  },
});
