/*
 * Apertura y migración de la base SQLite con sql.js (WASM, sin módulos nativos).
 * El esquema y las migraciones replican data/AppDatabase.kt (versión 3 de Room),
 * incluida room_master_table, así el archivo sigue siendo compatible con las
 * otras apps (una base copiada del teléfono o del Compose abre igual).
 */
'use strict';

const fs = require('fs');
const path = require('path');
const initSqlJs = require('sql.js');

const DATABASE_VERSION = 3;

// Hash de identidad que Room publica en schemas/.../3.json: sin él, Room
// rechazaría el archivo al abrirlo desde la app Android o Compose.
const ROOM_IDENTITY_HASH = 'c0a9ccb9418782b82120b1ab393ea8e3';

// DDL exacto de la versión 3, según schemas/com.gustavo.escaner.data.AppDatabase/3.json.
const CREATE_SCHEMA_V3 = [
  'CREATE TABLE IF NOT EXISTS `products` (`barcode` TEXT NOT NULL, `name` TEXT NOT NULL, ' +
    '`priceCents` INTEGER NOT NULL, PRIMARY KEY(`barcode`))',
  'CREATE TABLE IF NOT EXISTS `sales` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, ' +
    '`createdAt` INTEGER NOT NULL, `totalCents` INTEGER NOT NULL)',
  'CREATE INDEX IF NOT EXISTS `index_sales_createdAt` ON `sales` (`createdAt`)',
  'CREATE TABLE IF NOT EXISTS `sale_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, ' +
    '`saleId` INTEGER NOT NULL, `barcode` TEXT NOT NULL, `productName` TEXT NOT NULL, ' +
    '`unitPriceCents` INTEGER NOT NULL, `quantity` INTEGER NOT NULL, ' +
    'FOREIGN KEY(`saleId`) REFERENCES `sales`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )',
  'CREATE INDEX IF NOT EXISTS `index_sale_items_saleId` ON `sale_items` (`saleId`)',
  'CREATE TABLE IF NOT EXISTS `remembered_products` (`normalizedName` TEXT NOT NULL, ' +
    '`displayName` TEXT NOT NULL, `priceCents` INTEGER NOT NULL, PRIMARY KEY(`normalizedName`))',
];

// AppDatabase.MIGRATION_1_2: acelera la consulta diaria sin tocar ninguna fila.
const MIGRATION_1_2 = [
  'CREATE INDEX IF NOT EXISTS `index_sales_createdAt` ON `sales` (`createdAt`)',
];

// AppDatabase.MIGRATION_2_3: crea el catálogo persistente y lo siembra con lo ya
// vendido; para cada nombre distinto queda el precio de su venta más reciente.
const MIGRATION_2_3 = [
  'CREATE TABLE IF NOT EXISTS `remembered_products` ' +
    '(`normalizedName` TEXT NOT NULL, `displayName` TEXT NOT NULL, ' +
    '`priceCents` INTEGER NOT NULL, PRIMARY KEY(`normalizedName`))',
  'INSERT INTO remembered_products ' +
    '(normalizedName, displayName, priceCents) ' +
    'SELECT LOWER(TRIM(si.productName)), TRIM(si.productName), ' +
    'si.unitPriceCents ' +
    'FROM sale_items si ' +
    'JOIN sales s ON s.id = si.saleId ' +
    'WHERE si.id = (' +
    'SELECT si2.id FROM sale_items si2 ' +
    'JOIN sales s2 ON s2.id = si2.saleId ' +
    'WHERE LOWER(TRIM(si2.productName)) = LOWER(TRIM(si.productName)) ' +
    'ORDER BY s2.createdAt DESC, si2.id DESC LIMIT 1' +
    ')',
];

let sqlJsPromise = null;

function loadSqlJs() {
  if (!sqlJsPromise) {
    sqlJsPromise = initSqlJs({
      locateFile: (file) => path.join(path.dirname(require.resolve('sql.js')), file),
    });
  }
  return sqlJsPromise;
}

function writeRoomIdentityHash(db) {
  db.run('CREATE TABLE IF NOT EXISTS room_master_table ' +
    '(id INTEGER PRIMARY KEY, identity_hash TEXT)');
  const stmt = db.prepare(
    'INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES(42, ?)');
  try {
    stmt.run([ROOM_IDENTITY_HASH]);
  } finally {
    stmt.free();
  }
}

function runInTransaction(db, statements) {
  db.run('BEGIN IMMEDIATE');
  try {
    for (const sql of statements) db.run(sql);
    writeRoomIdentityHash(db);
    db.run(`PRAGMA user_version = ${DATABASE_VERSION}`);
    db.run('COMMIT');
  } catch (error) {
    db.run('ROLLBACK');
    throw error;
  }
}

/** Aplica el esquema v3 a una base nueva o las migraciones pendientes a una vieja. */
function migrateIfNeeded(db) {
  const result = db.exec('PRAGMA user_version');
  const version = result.length > 0 ? Number(result[0].values[0][0]) : 0;

  if (version === DATABASE_VERSION) return;
  if (version > DATABASE_VERSION) {
    throw new Error(`Versión de base de datos no soportada: ${version}`);
  }
  if (version === 0) {
    // Base nueva: Room crea directamente el esquema de la versión actual.
    runInTransaction(db, CREATE_SCHEMA_V3);
    return;
  }
  const pending = [];
  if (version < 2) pending.push(...MIGRATION_1_2);
  if (version < 3) pending.push(...MIGRATION_2_3);
  runInTransaction(db, pending);
}

class StoreDatabase {
  constructor(db, filePath) {
    this.db = db;
    this.filePath = filePath;
  }

  /**
   * Escribe la base completa a disco tras cada transacción de escritura:
   * archivo temporal + renombrado atómico, para no corromper la base si el
   * proceso muere a mitad de la escritura.
   */
  persist() {
    if (!this.filePath) return;
    const data = this.db.export();
    // sql.js reinicia la conexión al exportar y eso apaga las llaves foráneas:
    // hay que volver a encenderlas para que el borrado en cascada siga activo.
    this.db.run('PRAGMA foreign_keys = ON');
    const tempPath = `${this.filePath}.tmp-${process.pid}`;
    fs.mkdirSync(path.dirname(this.filePath), { recursive: true });
    fs.writeFileSync(tempPath, Buffer.from(data));
    fs.renameSync(tempPath, this.filePath);
  }

  close() {
    this.db.close();
  }
}

/** Abre (o crea) la base y deja aplicadas las migraciones hasta la versión 3. */
async function openDatabase(filePath) {
  const SQL = await loadSqlJs();
  let db;
  if (filePath && fs.existsSync(filePath)) {
    const content = fs.readFileSync(filePath);
    db = content.length > 0 ? new SQL.Database(content) : new SQL.Database();
  } else {
    db = new SQL.Database();
  }
  // Las llaves foráneas van por conexión; sin esto el borrado en cascada no actúa.
  db.run('PRAGMA foreign_keys = ON');
  migrateIfNeeded(db);
  return new StoreDatabase(db, filePath);
}

module.exports = {
  DATABASE_VERSION,
  ROOM_IDENTITY_HASH,
  StoreDatabase,
  openDatabase,
};
