/*
 * Lógica de UI del renderer: puerto de ui/StoreApp.kt y ui/StoreViewModel.kt.
 * El estado que en Kotlin vive en StateFlows aquí son campos del objeto `ui`;
 * cada cambio vuelve a pintar las pantallas (las "recomposiciones").
 */
'use strict';

const { formatMoney, formatCentsForInput, parsePriceToCents } = window.EscanerMoney;
const { rememberedProductKey } = window.EscanerRememberedProductKey;
const { formatDailyDate, formatSaleTime } = window.EscanerDates;
const { suggestedRememberedProducts } = window.EscanerSuggestions;

// Filtro del campo precio: Char.isDigit() de Kotlin admite dígitos Unicode.
const PRICE_FIELD_PATTERN = /^[\p{Nd},.]*$/u;
const PRICE_FIELD_MAX_LENGTH = 12;
const NAME_FIELD_MAX_LENGTH = 80;
const SNACKBAR_DURATION_MILLIS = 4000;

// ---------------------------------------------------------------------------
// Referencias del DOM
// ---------------------------------------------------------------------------
const screenDaily = document.getElementById('screen-daily');
const screenCatalog = document.getElementById('screen-catalog');

const summaryDate = document.getElementById('summary-date');
const summaryTotal = document.getElementById('summary-total');
const summaryCount = document.getElementById('summary-count');
const btnOpenCatalog = document.getElementById('btn-open-catalog');
const btnNewSale = document.getElementById('btn-new-sale');
const btnShare = document.getElementById('btn-share');
const dailyEmpty = document.getElementById('daily-empty');
const dailyDetailTitle = document.getElementById('daily-detail-title');
const salesListEl = document.getElementById('sales-list');

const btnBack = document.getElementById('btn-back');
const catalogCount = document.getElementById('catalog-count');
const catalogEmpty = document.getElementById('catalog-empty');
const productsListEl = document.getElementById('products-list');

const dlgManual = document.getElementById('dlg-manual');
const tfManualName = document.getElementById('tf-manual-name');
const tfManualPrice = document.getElementById('tf-manual-price');
const inputName = document.getElementById('input-name');
const inputPrice = document.getElementById('input-price');
const suggestionsEl = document.getElementById('suggestions');
const manualPriceSupporting = document.getElementById('manual-price-supporting');
const btnManualCancel = document.getElementById('btn-manual-cancel');
const btnManualSave = document.getElementById('btn-manual-save');
const btnManualSaveText = document.getElementById('btn-manual-save-text');
const manualSpinner = btnManualSave.querySelector('.spinner');

const dlgDelete = document.getElementById('dlg-delete');
const deleteQuestion = document.getElementById('delete-question');
const btnDeleteCancel = document.getElementById('btn-delete-cancel');
const btnDeleteConfirm = document.getElementById('btn-delete-confirm');
const btnDeleteConfirmText = document.getElementById('btn-delete-confirm-text');
const deleteSpinner = btnDeleteConfirm.querySelector('.spinner');

const dlgEdit = document.getElementById('dlg-edit');
const tfEditName = document.getElementById('tf-edit-name');
const tfEditPrice = document.getElementById('tf-edit-price');
const inputEditName = document.getElementById('input-edit-name');
const inputEditPrice = document.getElementById('input-edit-price');
const editPriceSupporting = document.getElementById('edit-price-supporting');
const btnEditCancel = document.getElementById('btn-edit-cancel');
const btnEditSave = document.getElementById('btn-edit-save');

const snackbarEl = document.getElementById('snackbar');

const CHEVRON_DOWN_PATH = 'M16.59 8.59 12 13.17 7.41 8.59 6 10l6 6 6-6z';
const CHEVRON_UP_PATH = 'M12 8l-6 6 1.41 1.41L12 10.83l4.59 4.58L18 14z';
const DELETE_PATH = 'M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z';
const EDIT_PATH = 'M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04c.39-.39.39-1.02 0-1.41l-2.34-2.34c-.39-.39-1.02-.39-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z';

// ---------------------------------------------------------------------------
// Estado de la UI (los StateFlow del StoreViewModel)
// ---------------------------------------------------------------------------
const ui = {
  screen: 'daily', // AppScreen.DailySummary | AppScreen.Catalog
  date: null, // "yyyy-MM-dd" del día mostrado
  sales: [],
  rememberedProducts: [],
  manualSaleEntryOpen: false,
  isSavingManualSale: false,
  deletingSaleId: null,
  salePendingDeletionId: null,
  isPreparingShare: false,
  expandedSaleIds: new Set(),
};

// Estado interno de los diálogos (el rememberSaveable de Compose).
let manualTriedToSave = false;
let manualAutofilledPrice = null;
let manualLastAcceptedPrice = '';
let editTriedToSave = false;
let editLastAcceptedPrice = '';
let editingProductKey = null;

// ---------------------------------------------------------------------------
// Snackbar: cola como SnackbarHostState.showSnackbar (un mensaje a la vez)
// ---------------------------------------------------------------------------
const snackbarQueue = [];
let snackbarVisible = false;

function showSnackbar(message) {
  snackbarQueue.push(message);
  if (!snackbarVisible) showNextSnackbar();
}

function showNextSnackbar() {
  const message = snackbarQueue.shift();
  if (message === undefined) {
    snackbarVisible = false;
    return;
  }
  snackbarVisible = true;
  snackbarEl.textContent = message;
  snackbarEl.hidden = false;
  setTimeout(() => {
    snackbarEl.hidden = true;
    showNextSnackbar();
  }, SNACKBAR_DURATION_MILLIS);
}

// ---------------------------------------------------------------------------
// Utilidades de pintado
// ---------------------------------------------------------------------------
function plural(count, singular) {
  return `${count} ${singular}${count === 1 ? '' : 's'}`;
}

function svgIcon(pathData, className) {
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  svg.setAttribute('viewBox', '0 0 24 24');
  svg.setAttribute('class', className);
  svg.setAttribute('aria-hidden', 'true');
  const path = document.createElementNS('http://www.w3.org/2000/svg', 'path');
  path.setAttribute('d', pathData);
  svg.appendChild(path);
  return svg;
}

function textSpan(className, text) {
  const span = document.createElement('span');
  span.className = className;
  span.textContent = text;
  return span;
}

// ---------------------------------------------------------------------------
// Pantalla: Ventas de hoy
// ---------------------------------------------------------------------------
function renderDailyScreen() {
  const sales = ui.sales;
  const totalCents = sales.reduce((sum, sale) => sum + sale.sale.totalCents, 0);

  summaryDate.textContent = ui.date ? formatDailyDate(ui.date) : '';
  summaryTotal.textContent = formatMoney(totalCents);
  summaryCount.textContent = plural(sales.length, 'venta');

  btnNewSale.disabled =
    ui.manualSaleEntryOpen || ui.isSavingManualSale || ui.deletingSaleId !== null;
  btnShare.disabled =
    sales.length === 0 ||
    ui.manualSaleEntryOpen ||
    ui.isSavingManualSale ||
    ui.deletingSaleId !== null ||
    ui.isPreparingShare;

  dailyEmpty.hidden = sales.length !== 0;
  dailyDetailTitle.hidden = sales.length === 0;
  renderSalesList();
}

function renderSalesList() {
  salesListEl.textContent = '';
  const deleteEnabled =
    ui.deletingSaleId === null && !ui.manualSaleEntryOpen && !ui.isSavingManualSale;
  for (const saleWithItems of ui.sales) {
    salesListEl.appendChild(buildSaleCard(saleWithItems, deleteEnabled));
  }
}

function buildSaleCard(saleWithItems, deleteEnabled) {
  const saleId = saleWithItems.sale.id;
  const time = formatSaleTime(saleWithItems.sale.createdAt);
  const units = saleWithItems.items.reduce((sum, item) => sum + item.quantity, 0);
  const expanded = ui.expandedSaleIds.has(saleId);

  const card = document.createElement('section');
  card.className = 'card sale-card';

  const row = document.createElement('div');
  row.className = 'sale-row';

  const expandButton = document.createElement('button');
  expandButton.type = 'button';
  expandButton.className = 'sale-expand';
  expandButton.setAttribute('aria-expanded', String(expanded));
  expandButton.setAttribute('aria-label', expanded ? 'Ocultar productos' : 'Ver productos');

  const head = document.createElement('span');
  head.className = 'sale-head';
  head.appendChild(textSpan('sale-time', time));
  head.appendChild(textSpan('sale-units', plural(units, 'producto')));
  expandButton.appendChild(head);
  expandButton.appendChild(textSpan('sale-total', formatMoney(saleWithItems.sale.totalCents)));
  expandButton.appendChild(svgIcon(expanded ? CHEVRON_UP_PATH : CHEVRON_DOWN_PATH, 'sale-chevron'));
  expandButton.addEventListener('click', () => {
    if (ui.expandedSaleIds.has(saleId)) {
      ui.expandedSaleIds.delete(saleId);
    } else {
      ui.expandedSaleIds.add(saleId);
    }
    renderSalesList();
  });

  const deleteButton = document.createElement('button');
  deleteButton.type = 'button';
  deleteButton.className = 'icon-button sale-delete';
  deleteButton.setAttribute('aria-label', `Eliminar venta de ${time}`);
  deleteButton.title = `Eliminar venta de ${time}`;
  deleteButton.disabled = !deleteEnabled;
  deleteButton.appendChild(svgIcon(DELETE_PATH, 'icon'));
  deleteButton.addEventListener('click', () => requestDeleteSale(saleId));

  row.appendChild(expandButton);
  row.appendChild(deleteButton);
  card.appendChild(row);

  if (expanded) {
    const itemsBox = document.createElement('div');
    itemsBox.className = 'sale-items';
    const divider = document.createElement('hr');
    divider.className = 'divider';
    itemsBox.appendChild(divider);
    for (const item of saleWithItems.items) {
      const itemRow = document.createElement('div');
      itemRow.className = 'sale-item';
      itemRow.appendChild(textSpan('sale-item-name', `${item.productName} × ${item.quantity}`));
      itemRow.appendChild(
        textSpan('sale-item-subtotal', formatMoney(item.unitPriceCents * item.quantity)),
      );
      itemsBox.appendChild(itemRow);
    }
    card.appendChild(itemsBox);
  }

  return card;
}

// ---------------------------------------------------------------------------
// Diálogo: Venta manual
// ---------------------------------------------------------------------------
function openManualSaleEntry() {
  // synchronized(eventEnqueueLock) del ViewModel.
  if (ui.manualSaleEntryOpen || ui.isSavingManualSale || ui.deletingSaleId !== null) return;
  ui.manualSaleEntryOpen = true;
  inputName.value = '';
  setManualPrice('');
  manualAutofilledPrice = null;
  manualTriedToSave = false;
  dlgManual.hidden = false;
  renderManualDialogState();
  renderDailyScreen();
  inputName.focus();
}

function cancelManualSaleEntry() {
  if (ui.isSavingManualSale) return;
  ui.manualSaleEntryOpen = false;
  dlgManual.hidden = true;
  renderDailyScreen();
}

function setManualPrice(value) {
  inputPrice.value = value;
  manualLastAcceptedPrice = value;
}

function onManualNameInput() {
  if (inputName.value.length > NAME_FIELD_MAX_LENGTH) {
    inputName.value = inputName.value.slice(0, NAME_FIELD_MAX_LENGTH);
  }
  const newName = inputName.value;
  // Autocompleta el precio si el nombre ya se vendió antes, solo mientras el
  // campo precio esté vacío o siga igual al último valor autocompletado.
  const key = rememberedProductKey(newName);
  if (key.length > 0 && (inputPrice.value === '' || inputPrice.value === manualAutofilledPrice)) {
    const remembered = ui.rememberedProducts.find(
      (product) => product.normalizedName === key,
    );
    if (remembered) {
      const formatted = formatCentsForInput(remembered.priceCents);
      setManualPrice(formatted);
      manualAutofilledPrice = formatted;
    }
  }
  renderManualDialogState();
}

function onManualPriceInput() {
  const value = inputPrice.value;
  if (value.length <= PRICE_FIELD_MAX_LENGTH && PRICE_FIELD_PATTERN.test(value)) {
    manualLastAcceptedPrice = value;
  } else {
    inputPrice.value = manualLastAcceptedPrice;
  }
  renderManualDialogState();
}

function renderSuggestions() {
  suggestionsEl.textContent = '';
  const suggestions = suggestedRememberedProducts(inputName.value, ui.rememberedProducts);
  for (const suggestion of suggestions) {
    const row = document.createElement('button');
    row.type = 'button';
    row.className = 'suggestion-row';
    row.appendChild(textSpan('suggestion-name', suggestion.displayName));
    row.appendChild(textSpan('suggestion-price', formatMoney(suggestion.priceCents)));
    row.addEventListener('click', () => {
      inputName.value = suggestion.displayName;
      const formatted = formatCentsForInput(suggestion.priceCents);
      setManualPrice(formatted);
      manualAutofilledPrice = formatted;
      renderManualDialogState();
    });
    suggestionsEl.appendChild(row);
  }
}

function renderManualDialogState() {
  const name = inputName.value;
  const price = inputPrice.value;
  const parsedPrice = parsePriceToCents(price);
  const valid = name.trim().length > 0 && parsedPrice !== null;
  const saving = ui.isSavingManualSale;

  tfManualName.classList.toggle('error', manualTriedToSave && name.trim().length === 0);
  tfManualPrice.classList.toggle('error', manualTriedToSave && parsedPrice === null);
  tfManualName.classList.toggle('disabled', saving);
  tfManualPrice.classList.toggle('disabled', saving);
  inputName.disabled = saving;
  inputPrice.disabled = saving;

  if (manualTriedToSave && parsedPrice === null) {
    manualPriceSupporting.textContent = 'Ingresa un precio mayor que cero';
    manualPriceSupporting.hidden = false;
  } else if (manualAutofilledPrice !== null && price === manualAutofilledPrice) {
    manualPriceSupporting.textContent = 'Precio recordado de ventas anteriores';
    manualPriceSupporting.hidden = false;
  } else {
    manualPriceSupporting.hidden = true;
  }

  renderSuggestions();

  btnManualCancel.disabled = saving;
  btnManualSave.disabled = !valid || saving;
  manualSpinner.hidden = !saving;
  btnManualSaveText.textContent = saving ? 'Guardando…' : 'Guardar venta';
}

function submitManualSale() {
  manualTriedToSave = true;
  renderManualDialogState();
  const cents = parsePriceToCents(inputPrice.value);
  if (cents === null) return;
  if (inputName.value.trim().length === 0) return;
  saveManualSale(inputName.value, cents);
}

/** Puerto de StoreViewModel.saveManualSale. */
async function saveManualSale(name, priceCents) {
  const cleanName = name.trim();
  if (cleanName.length === 0) {
    showSnackbar('Ingresa el nombre del producto');
    return;
  }
  if (!(priceCents > 0)) {
    showSnackbar('Ingresa un precio mayor que cero');
    return;
  }

  if (!ui.manualSaleEntryOpen || ui.isSavingManualSale || ui.deletingSaleId !== null) return;
  ui.isSavingManualSale = true;
  renderManualDialogState();
  renderDailyScreen();

  let saved = false;
  try {
    const result = await window.tienda.saveManualSale(cleanName, priceCents);
    if (!result || !result.ok) throw new Error('saveManualSale falló');
    saved = true;
    ui.manualSaleEntryOpen = false;
    dlgManual.hidden = true;
    showSnackbar('Venta manual guardada correctamente');
  } catch {
    showSnackbar('No se pudo guardar la venta; inténtalo otra vez');
  } finally {
    ui.isSavingManualSale = false;
    if (!saved) ui.manualSaleEntryOpen = true;
    if (ui.manualSaleEntryOpen) renderManualDialogState();
    renderDailyScreen();
  }
}

// ---------------------------------------------------------------------------
// Diálogo: Eliminar venta
// ---------------------------------------------------------------------------
function pendingDeletionSale() {
  return ui.sales.find((sale) => sale.sale.id === ui.salePendingDeletionId) || null;
}

function requestDeleteSale(saleId) {
  if (ui.deletingSaleId !== null) return;
  ui.salePendingDeletionId = saleId;
  renderDeleteDialog();
}

function cancelDeleteSale() {
  if (ui.deletingSaleId !== null) return;
  ui.salePendingDeletionId = null;
  renderDeleteDialog();
}

function renderDeleteDialog() {
  const saleWithItems = pendingDeletionSale();
  if (!saleWithItems) {
    dlgDelete.hidden = true;
    return;
  }
  const deleting = ui.deletingSaleId === saleWithItems.sale.id;
  dlgDelete.hidden = false;
  const time = formatSaleTime(saleWithItems.sale.createdAt);
  const total = formatMoney(saleWithItems.sale.totalCents);
  deleteQuestion.textContent = `¿Eliminar la venta de ${time} por ${total}?`;
  btnDeleteCancel.disabled = deleting;
  btnDeleteConfirm.disabled = deleting;
  deleteSpinner.hidden = !deleting;
  btnDeleteConfirmText.textContent = deleting ? 'Eliminando…' : 'Eliminar venta';
}

/** Puerto de StoreViewModel.deleteSale. */
async function deleteSale(saleId) {
  if (!(saleId > 0)) {
    showSnackbar('No se pudo eliminar la venta; la venta no es válida');
    return;
  }
  if (ui.deletingSaleId !== null || ui.manualSaleEntryOpen || ui.isSavingManualSale) return;

  ui.deletingSaleId = saleId;
  renderDeleteDialog();
  renderDailyScreen();

  try {
    const result = await window.tienda.deleteSale(saleId);
    showSnackbar(
      result && result.ok
        ? 'Venta eliminada correctamente'
        : 'No se pudo eliminar la venta; no se borró ningún dato',
    );
  } catch {
    showSnackbar('No se pudo eliminar la venta; no se borró ningún dato');
  } finally {
    ui.deletingSaleId = null;
    renderDeleteDialog();
    renderDailyScreen();
  }
}

// ---------------------------------------------------------------------------
// Pantalla: Productos
// ---------------------------------------------------------------------------
function renderCatalogScreen() {
  const products = ui.rememberedProducts;
  catalogCount.hidden = products.length === 0;
  catalogCount.textContent = plural(products.length, 'producto');
  catalogEmpty.hidden = products.length !== 0;

  productsListEl.textContent = '';
  for (const product of products) {
    const card = document.createElement('section');
    card.className = 'card product-card';

    const row = document.createElement('button');
    row.type = 'button';
    row.className = 'product-row';

    const head = document.createElement('span');
    head.className = 'product-head';
    head.appendChild(textSpan('product-name', product.displayName));
    head.appendChild(textSpan('product-hint', 'Toca para editar'));
    row.appendChild(head);
    row.appendChild(textSpan('product-price', formatMoney(product.priceCents)));
    row.appendChild(svgIcon(EDIT_PATH, 'product-edit'));
    row.addEventListener('click', () => openEditProductDialog(product));

    card.appendChild(row);
    productsListEl.appendChild(card);
  }
}

// ---------------------------------------------------------------------------
// Diálogo: Editar producto
// ---------------------------------------------------------------------------
function openEditProductDialog(product) {
  editingProductKey = product.normalizedName;
  inputEditName.value = product.displayName;
  setEditPrice(formatCentsForInput(product.priceCents));
  editTriedToSave = false;
  dlgEdit.hidden = false;
  renderEditDialogState();
}

function closeEditProductDialog() {
  editingProductKey = null;
  dlgEdit.hidden = true;
}

function setEditPrice(value) {
  inputEditPrice.value = value;
  editLastAcceptedPrice = value;
}

function onEditNameInput() {
  if (inputEditName.value.length > NAME_FIELD_MAX_LENGTH) {
    inputEditName.value = inputEditName.value.slice(0, NAME_FIELD_MAX_LENGTH);
  }
  renderEditDialogState();
}

function onEditPriceInput() {
  const value = inputEditPrice.value;
  if (value.length <= PRICE_FIELD_MAX_LENGTH && PRICE_FIELD_PATTERN.test(value)) {
    editLastAcceptedPrice = value;
  } else {
    inputEditPrice.value = editLastAcceptedPrice;
  }
  renderEditDialogState();
}

function renderEditDialogState() {
  const name = inputEditName.value;
  const parsedPrice = parsePriceToCents(inputEditPrice.value);
  const valid = name.trim().length > 0 && parsedPrice !== null;

  tfEditName.classList.toggle('error', editTriedToSave && name.trim().length === 0);
  tfEditPrice.classList.toggle('error', editTriedToSave && parsedPrice === null);

  if (editTriedToSave && parsedPrice === null) {
    editPriceSupporting.textContent = 'Ingresa un precio mayor que cero';
    editPriceSupporting.hidden = false;
  } else {
    editPriceSupporting.hidden = true;
  }

  btnEditSave.disabled = !valid;
}

function submitEditProduct() {
  editTriedToSave = true;
  renderEditDialogState();
  const cents = parsePriceToCents(inputEditPrice.value);
  if (cents === null) return;
  const name = inputEditName.value;
  if (name.trim().length === 0) return;
  const key = editingProductKey;
  closeEditProductDialog();
  updateRememberedProduct(key, name, cents);
}

/** Puerto de StoreViewModel.updateRememberedProduct. */
async function updateRememberedProduct(currentNormalizedName, newName, newPriceCents) {
  const cleanName = newName.trim();
  if (cleanName.length === 0) {
    showSnackbar('Ingresa el nombre del producto');
    return;
  }
  if (!(newPriceCents > 0)) {
    showSnackbar('Ingresa un precio mayor que cero');
    return;
  }

  try {
    const result = await window.tienda.updateRememberedProduct(
      currentNormalizedName,
      cleanName,
      newPriceCents,
    );
    showSnackbar(
      result && result.ok
        ? 'Producto actualizado correctamente'
        : 'No se pudo actualizar el producto; inténtalo otra vez',
    );
  } catch {
    showSnackbar('No se pudo actualizar el producto; inténtalo otra vez');
  }
}

// ---------------------------------------------------------------------------
// Enviar por WhatsApp: el PDF lo genera el proceso principal
// ---------------------------------------------------------------------------
async function shareDailySales() {
  if (ui.isPreparingShare) return;
  ui.isPreparingShare = true;
  renderDailyScreen();

  try {
    const result = await window.tienda.shareDailySalesPdf();
    if (!result || !result.ok) {
      if (result && result.reason === 'empty') {
        showSnackbar('Todavía no hay ventas guardadas hoy');
      } else {
        showSnackbar('No se pudo preparar el PDF de ventas; inténtalo otra vez');
      }
    } else if (!result.revealed) {
      showSnackbar('No hay una aplicación disponible para compartir las ventas');
    }
  } catch {
    showSnackbar('No se pudo preparar el PDF de ventas; inténtalo otra vez');
  } finally {
    ui.isPreparingShare = false;
    renderDailyScreen();
  }
}

// ---------------------------------------------------------------------------
// Pantallas y ciclo de vida
// ---------------------------------------------------------------------------
function renderScreens() {
  screenDaily.hidden = ui.screen !== 'daily';
  screenCatalog.hidden = ui.screen !== 'catalog';
  renderDailyScreen();
  renderCatalogScreen();
  renderDeleteDialog();
}

async function refetchState() {
  const state = await window.tienda.getState();
  ui.date = state.date;
  ui.sales = state.sales;
  ui.rememberedProducts = state.rememberedProducts;
  renderScreens();
  // El catálogo alimenta las sugerencias del diálogo abierto, como el Flow de Kotlin.
  if (ui.manualSaleEntryOpen) renderManualDialogState();
}

btnOpenCatalog.addEventListener('click', () => {
  ui.screen = 'catalog';
  renderScreens();
});

btnBack.addEventListener('click', () => {
  ui.screen = 'daily';
  renderScreens();
});

btnNewSale.addEventListener('click', openManualSaleEntry);
btnShare.addEventListener('click', shareDailySales);
btnManualCancel.addEventListener('click', cancelManualSaleEntry);
btnManualSave.addEventListener('click', submitManualSale);
btnDeleteCancel.addEventListener('click', cancelDeleteSale);
btnDeleteConfirm.addEventListener('click', () => {
  const saleWithItems = pendingDeletionSale();
  if (saleWithItems && ui.deletingSaleId === null) deleteSale(saleWithItems.sale.id);
});
btnEditCancel.addEventListener('click', closeEditProductDialog);
btnEditSave.addEventListener('click', submitEditProduct);

inputName.addEventListener('input', onManualNameInput);
inputPrice.addEventListener('input', onManualPriceInput);
inputEditName.addEventListener('input', onEditNameInput);
inputEditPrice.addEventListener('input', onEditPriceInput);

// ImeAction.Next en el nombre e ImeAction.Done en el precio.
inputName.addEventListener('keydown', (event) => {
  if (event.key === 'Enter') {
    event.preventDefault();
    inputPrice.focus();
  }
});
inputPrice.addEventListener('keydown', (event) => {
  if (event.key !== 'Enter') return;
  event.preventDefault();
  const parsed = parsePriceToCents(inputPrice.value);
  const valid = inputName.value.trim().length > 0 && parsed !== null;
  if (valid && !ui.isSavingManualSale) submitManualSale();
});
inputEditName.addEventListener('keydown', (event) => {
  if (event.key === 'Enter') {
    event.preventDefault();
    inputEditPrice.focus();
  }
});
inputEditPrice.addEventListener('keydown', (event) => {
  if (event.key !== 'Enter') return;
  event.preventDefault();
  const parsed = parsePriceToCents(inputEditPrice.value);
  const valid = inputEditName.value.trim().length > 0 && parsed !== null;
  if (valid) submitEditProduct();
});

// Clic fuera del diálogo = onDismissRequest de AlertDialog.
dlgManual.addEventListener('click', (event) => {
  if (event.target === dlgManual) cancelManualSaleEntry();
});
dlgDelete.addEventListener('click', (event) => {
  if (event.target === dlgDelete) cancelDeleteSale();
});
dlgEdit.addEventListener('click', (event) => {
  if (event.target === dlgEdit) closeEditProductDialog();
});

// Equivalente de escritorio del BackHandler: Escape vuelve a la pantalla diaria.
window.addEventListener('keydown', (event) => {
  if (event.key !== 'Escape') return;
  const anyDialogOpen = !dlgManual.hidden || !dlgDelete.hidden || !dlgEdit.hidden;
  if (!anyDialogOpen && ui.screen === 'catalog') {
    ui.screen = 'daily';
    renderScreens();
  }
});

// El observador ON_RESUME de escritorio: refrescar el día al enfocar la ventana.
window.addEventListener('focus', refetchState);
window.tienda.onStoreChanged(refetchState);
refetchState();
