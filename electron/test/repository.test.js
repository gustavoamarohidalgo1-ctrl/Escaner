'use strict';

// Espejo de SaleDeletionPersistenceTest.kt y RememberedProductsTest.kt,
// corriendo contra sql.js en Node (el mismo motor que usa la app).
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const os = require('os');
const path = require('path');
const initSqlJs = require('sql.js');
const { openDatabase, DATABASE_VERSION, ROOM_IDENTITY_HASH } = require('../main/database');
const { StoreRepository } = require('../main/repository');
const { rememberedProductKey } = require('../shared/rememberedProductKey');
const { dayBoundsAt } = require('../shared/dates');

function tempDir() {
  return fs.mkdtempSync(path.join(os.tmpdir(), 'escaner-electron-test-'));
}

async function openRepository(filePath) {
  const database = await openDatabase(filePath);
  return { database, repository: new StoreRepository(database) };
}

function countRows(db, table, column, value) {
  const sql = column
    ? `SELECT COUNT(*) AS n FROM ${table} WHERE ${column} = ?`
    : `SELECT COUNT(*) AS n FROM ${table}`;
  const stmt = db.prepare(sql);
  try {
    if (column) stmt.bind([value]);
    stmt.step();
    return stmt.getAsObject().n;
  } finally {
    stmt.free();
  }
}

test('saveManualSale crea una venta completa de un ítem y recuerda el producto', async () => {
  const dir = tempDir();
  try {
    const { database, repository } = await openRepository(path.join(dir, 'test.db'));
    repository.saveManualSale('  Servicio de recarga  ', 1275, 1000);

    const sales = repository.getSalesBetween(0, 3000);
    assert.equal(sales.length, 1);
    const manualSale = sales[0];
    assert.equal(manualSale.sale.createdAt, 1000);
    assert.equal(manualSale.sale.totalCents, 1275);
    assert.equal(manualSale.items.length, 1);
    const manualItem = manualSale.items[0];
    assert.equal(manualItem.productName, 'Servicio de recarga');
    assert.equal(manualItem.unitPriceCents, 1275);
    assert.equal(manualItem.quantity, 1);
    assert.equal(manualItem.barcode, '');
    assert.equal(countRows(database.db, 'products'), 0);

    const remembered = repository.getRememberedProducts();
    assert.equal(remembered.length, 1);
    assert.equal(remembered[0].displayName, 'Servicio de recarga');
    assert.equal(remembered[0].priceCents, 1275);
    database.close();
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('la venta manual conserva el primer nombre visible y el último precio', async () => {
  const dir = tempDir();
  try {
    const { database, repository } = await openRepository(path.join(dir, 'test.db'));
    repository.saveManualSale('Inca Kola 500ml', 350);
    repository.saveManualSale('  inca   kola 500ml ', 400);

    const products = repository.getRememberedProducts();
    assert.equal(products.length, 1);
    assert.equal(products[0].displayName, 'Inca Kola 500ml');
    assert.equal(products[0].normalizedName, rememberedProductKey('Inca Kola 500ml'));
    assert.equal(products[0].priceCents, 400);
    database.close();
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('el catálogo recordado se ordena sin distinguir mayúsculas', async () => {
  const dir = tempDir();
  try {
    const { database, repository } = await openRepository(path.join(dir, 'test.db'));
    repository.saveManualSale('zanahoria', 100);
    repository.saveManualSale('Agua', 200);
    repository.saveManualSale('Pan', 150);

    assert.deepEqual(
      repository.getRememberedProducts().map((product) => product.displayName),
      ['Agua', 'Pan', 'zanahoria'],
    );
    database.close();
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('la venta aparece en el rango de su día y no en el de otro día', async () => {
  const dir = tempDir();
  try {
    const { database, repository } = await openRepository(path.join(dir, 'test.db'));
    // Un instante fijo cualquiera: 18 de julio de 2026, 15:45 locales.
    const instant = new Date(2026, 6, 18, 15, 45).getTime();
    repository.saveManualSale('Gaseosa', 350, instant);

    const today = dayBoundsAt(instant);
    const nextDay = dayBoundsAt(today.endExclusive + 60 * 1000);

    const todaySales = repository.getSalesBetween(today.startInclusive, today.endExclusive);
    assert.equal(todaySales.length, 1);
    assert.equal(todaySales[0].sale.totalCents, 350);

    const nextDaySales = repository.getSalesBetween(
      nextDay.startInclusive,
      nextDay.endExclusive,
    );
    assert.equal(nextDaySales.length, 0);
    database.close();
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('eliminar una venta borra sus ítems en cascada y conserva el producto recordado', async () => {
  const dir = tempDir();
  try {
    const { database, repository } = await openRepository(path.join(dir, 'test.db'));
    repository.saveManualSale('Leche', 450, 1000);
    repository.saveManualSale('Pan', 250, 2000);

    const before = repository.getSalesBetween(0, 3000);
    assert.equal(before.length, 2);
    const saleToDelete = before.find((sale) => sale.sale.createdAt === 1000);

    repository.deleteSale(saleToDelete.sale.id);

    const after = repository.getSalesBetween(0, 3000);
    assert.equal(after.length, 1);
    assert.equal(after[0].sale.createdAt, 2000);
    assert.equal(countRows(database.db, 'sale_items', 'saleId', saleToDelete.sale.id), 0);
    assert.equal(countRows(database.db, 'sales'), 1);
    // Eliminar una venta no borra el producto recordado.
    assert.equal(countRows(database.db, 'remembered_products'), 2);
    database.close();
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('eliminar una venta inexistente lanza error y no borra nada', async () => {
  const dir = tempDir();
  try {
    const { database, repository } = await openRepository(path.join(dir, 'test.db'));
    repository.saveManualSale('Pan', 250, 1000);
    assert.throws(() => repository.deleteSale(999), /La venta ya no existe/);
    assert.equal(countRows(database.db, 'sales'), 1);
    assert.equal(countRows(database.db, 'sale_items'), 1);
    database.close();
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('updateRememberedProduct renombra y re-precia', async () => {
  const dir = tempDir();
  try {
    const { database, repository } = await openRepository(path.join(dir, 'test.db'));
    repository.saveManualSale('Pan', 100);
    const original = repository.getRememberedProducts()[0];

    repository.updateRememberedProduct(original.normalizedName, 'Pan francés', 150);

    const updated = repository.getRememberedProducts();
    assert.equal(updated.length, 1);
    assert.equal(updated[0].displayName, 'Pan francés');
    assert.equal(updated[0].normalizedName, rememberedProductKey('Pan francés'));
    assert.equal(updated[0].priceCents, 150);
    database.close();
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('updateRememberedProduct a un nombre existente fusiona en una sola entrada', async () => {
  const dir = tempDir();
  try {
    const { database, repository } = await openRepository(path.join(dir, 'test.db'));
    repository.saveManualSale('Gaseosa', 300);
    repository.saveManualSale('Gaseosa grande', 500);
    const small = repository.getRememberedProducts()
      .find((product) => product.displayName === 'Gaseosa');

    repository.updateRememberedProduct(small.normalizedName, 'gaseosa GRANDE', 550);

    const products = repository.getRememberedProducts();
    assert.equal(products.length, 1);
    assert.equal(products[0].normalizedName, rememberedProductKey('Gaseosa grande'));
    assert.equal(products[0].priceCents, 550);
    database.close();
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('una venta manual que falla no recuerda el producto ni deja filas', async () => {
  const dir = tempDir();
  try {
    const { database, repository } = await openRepository(path.join(dir, 'test.db'));
    database.db.run(
      'CREATE TRIGGER reject_manual_sale BEFORE INSERT ON sale_items ' +
        "BEGIN SELECT RAISE(ABORT, 'forced manual sale failure'); END",
    );

    assert.throws(() => repository.saveManualSale('No debe recordarse', 500));

    assert.equal(repository.getRememberedProducts().length, 0);
    assert.equal(countRows(database.db, 'sales'), 0);
    assert.equal(countRows(database.db, 'sale_items'), 0);
    database.close();
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('los datos sobreviven a una exportación y recarga del archivo', async () => {
  const dir = tempDir();
  const filePath = path.join(dir, 'roundtrip.db');
  try {
    let sales;
    {
      const { database, repository } = await openRepository(filePath);
      repository.saveManualSale('Inca Kola 500ml', 350, 1000);
      repository.saveManualSale('  inca   kola 500ml ', 400, 2000);
      sales = repository.getSalesBetween(0, 3000);
      assert.ok(fs.existsSync(filePath), 'el archivo se escribió tras la venta');
      database.close();
    }
    {
      const { database, repository } = await openRepository(filePath);
      assert.deepEqual(repository.getSalesBetween(0, 3000), sales);
      const products = repository.getRememberedProducts();
      assert.equal(products.length, 1);
      assert.equal(products[0].displayName, 'Inca Kola 500ml');
      assert.equal(products[0].priceCents, 400);

      // La base queda lista para Room: versión 3 y hash de identidad publicado.
      const version = database.db.exec('PRAGMA user_version')[0].values[0][0];
      assert.equal(Number(version), DATABASE_VERSION);
      const hash = database.db
        .exec('SELECT identity_hash FROM room_master_table WHERE id = 42')[0].values[0][0];
      assert.equal(hash, ROOM_IDENTITY_HASH);
      database.close();
    }
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

// ---------------------------------------------------------------------------
// Migración 2 → 3 (espejo de RememberedProductsTest.migration_2_to_3_*)
// ---------------------------------------------------------------------------

const VERSION_2_IDENTITY_HASH = '7c409c2b304faaa253931002c6a8009f';

async function createVersion2Database(filePath, items) {
  const SQL = await initSqlJs();
  const db = new SQL.Database();
  db.run('CREATE TABLE products (barcode TEXT NOT NULL, name TEXT NOT NULL, ' +
    'priceCents INTEGER NOT NULL, PRIMARY KEY(barcode))');
  db.run('CREATE TABLE sales (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, ' +
    'createdAt INTEGER NOT NULL, totalCents INTEGER NOT NULL)');
  db.run('CREATE INDEX index_sales_createdAt ON sales (createdAt)');
  db.run('CREATE TABLE sale_items (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, ' +
    'saleId INTEGER NOT NULL, barcode TEXT NOT NULL, productName TEXT NOT NULL, ' +
    'unitPriceCents INTEGER NOT NULL, quantity INTEGER NOT NULL, ' +
    'FOREIGN KEY(saleId) REFERENCES sales(id) ON UPDATE NO ACTION ON DELETE CASCADE)');
  db.run('CREATE INDEX index_sale_items_saleId ON sale_items (saleId)');
  db.run('CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)');
  db.run(`INSERT INTO room_master_table (id, identity_hash) VALUES(42, '${VERSION_2_IDENTITY_HASH}')`);
  for (const [saleId, createdAt, totalCents] of items.map((item) => item.sale)) {
    db.run(`INSERT INTO sales (id, createdAt, totalCents) VALUES(${saleId}, ${createdAt}, ${totalCents})`);
  }
  for (const item of items) {
    const name = item.productName.replace(/'/g, "''");
    db.run('INSERT INTO sale_items (saleId, barcode, productName, unitPriceCents, quantity) ' +
      `VALUES(${item.saleId}, '', '${name}', ${item.unitPriceCents}, ${item.quantity})`);
  }
  db.run('PRAGMA user_version = 2');
  fs.writeFileSync(filePath, Buffer.from(db.export()));
  db.close();
}

test('la migración 2→3 conserva las ventas y siembra el catálogo recordado', async () => {
  const dir = tempDir();
  const filePath = path.join(dir, 'legacy.db');
  try {
    await createVersion2Database(filePath, [
      { sale: [1, 5000, 275], saleId: 1, productName: 'Producto anterior', unitPriceCents: 275, quantity: 1 },
    ]);

    const { database, repository } = await openRepository(filePath);
    const sales = repository.getSalesBetween(0, Number.MAX_SAFE_INTEGER);
    assert.equal(sales.length, 1);
    assert.equal(sales[0].sale.totalCents, 275);
    assert.equal(sales[0].items[0].productName, 'Producto anterior');

    // La migración siembra el catálogo con lo vendido antes de actualizar.
    const remembered = repository.getRememberedProducts();
    assert.equal(remembered.length, 1);
    assert.equal(remembered[0].displayName, 'Producto anterior');
    assert.equal(remembered[0].priceCents, 275);

    repository.saveManualSale('Producto nuevo', 500);
    assert.deepEqual(
      repository.getRememberedProducts().map((product) => product.displayName),
      ['Producto anterior', 'Producto nuevo'],
    );
    database.close();
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('la migración 2→3 conserva el precio más reciente por producto', async () => {
  const dir = tempDir();
  const filePath = path.join(dir, 'legacy-prices.db');
  try {
    await createVersion2Database(filePath, [
      { sale: [1, 1000, 300], saleId: 1, productName: 'Coca', unitPriceCents: 300, quantity: 1 },
      { sale: [2, 2000, 350], saleId: 2, productName: 'coca', unitPriceCents: 350, quantity: 1 },
      { sale: [3, 3000, 100], saleId: 3, productName: 'Pan', unitPriceCents: 100, quantity: 1 },
    ]);

    const { database, repository } = await openRepository(filePath);
    assert.equal(repository.getSalesBetween(0, Number.MAX_SAFE_INTEGER).length, 3);

    const remembered = repository.getRememberedProducts();
    assert.equal(remembered.length, 2);
    assert.equal(remembered[0].displayName, 'coca');
    assert.equal(remembered[0].priceCents, 350);
    assert.equal(remembered[1].displayName, 'Pan');
    assert.equal(remembered[1].priceCents, 100);
    database.close();
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});
