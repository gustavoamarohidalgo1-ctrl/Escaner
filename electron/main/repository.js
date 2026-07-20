/*
 * Puerto de data/StoreRepository.kt sobre sql.js: misma lógica de guardado,
 * borrado en cascada y catálogo de productos recordados. Los mensajes de error
 * internos repiten los de los require/check de Kotlin.
 */
'use strict';

const { rememberedProductKey } = require('../shared/rememberedProductKey');

function queryAll(db, sql, params = []) {
  const stmt = db.prepare(sql);
  try {
    stmt.bind(params);
    const rows = [];
    while (stmt.step()) rows.push(stmt.getAsObject());
    return rows;
  } finally {
    stmt.free();
  }
}

function queryOne(db, sql, params = []) {
  const rows = queryAll(db, sql, params);
  return rows.length > 0 ? rows[0] : null;
}

// compareBy(String.CASE_INSENSITIVE_ORDER) { it.productName }: orden estable e
// insensible a mayúsculas; Array.prototype.sort también es estable en V8.
function sortedItems(items) {
  return items.slice().sort((left, right) => {
    const leftName = left.productName.toLowerCase();
    const rightName = right.productName.toLowerCase();
    if (leftName < rightName) return -1;
    if (leftName > rightName) return 1;
    return 0;
  });
}

class StoreRepository {
  constructor(storeDatabase) {
    this.storeDatabase = storeDatabase;
    this.db = storeDatabase.db;
  }

  /** Transacción exclusiva; la base se escribe a disco solo si hay COMMIT. */
  runInTransaction(block) {
    this.db.run('BEGIN IMMEDIATE');
    try {
      const result = block();
      this.db.run('COMMIT');
      return result;
    } catch (error) {
      this.db.run('ROLLBACK');
      throw error;
    }
  }

  getRememberedProducts() {
    return queryAll(
      this.db,
      'SELECT normalizedName, displayName, priceCents FROM remembered_products ' +
        'ORDER BY displayName COLLATE NOCASE ASC, normalizedName ASC',
    );
  }

  getSalesBetween(startInclusive, endExclusive) {
    const sales = queryAll(
      this.db,
      'SELECT id, createdAt, totalCents FROM sales ' +
        'WHERE createdAt >= ? AND createdAt < ? ORDER BY createdAt DESC',
      [startInclusive, endExclusive],
    );
    return sales.map((sale) => ({
      sale,
      items: sortedItems(queryAll(
        this.db,
        'SELECT id, saleId, barcode, productName, unitPriceCents, quantity ' +
          'FROM sale_items WHERE saleId = ?',
        [sale.id],
      )),
    }));
  }

  saveManualSale(productName, priceCents, createdAt = Date.now()) {
    const normalizedName = String(productName).trim();
    if (normalizedName.length === 0) throw new Error('El nombre no puede estar vacío');
    if (!(Number.isInteger(priceCents) && priceCents > 0)) {
      throw new Error('El precio debe ser mayor que cero');
    }

    this.runInTransaction(() => {
      this.db.run(
        'INSERT INTO sales (createdAt, totalCents) VALUES (?, ?)',
        [createdAt, priceCents],
      );
      const saleId = queryOne(this.db, 'SELECT last_insert_rowid() AS id').id;
      this.db.run(
        'INSERT INTO sale_items (saleId, barcode, productName, unitPriceCents, quantity) ' +
          'VALUES (?, ?, ?, ?, ?)',
        [saleId, '', normalizedName, priceCents, 1],
      );
      // Recuerda el producto para autocompletar el precio la próxima vez.
      // Conserva el primer nombre visible y actualiza siempre al último precio.
      const key = rememberedProductKey(normalizedName);
      const existing = queryOne(
        this.db,
        'SELECT normalizedName FROM remembered_products WHERE normalizedName = ? LIMIT 1',
        [key],
      );
      if (existing) {
        this.db.run(
          'UPDATE remembered_products SET priceCents = ? WHERE normalizedName = ?',
          [priceCents, key],
        );
      } else {
        this.db.run(
          'INSERT OR REPLACE INTO remembered_products ' +
            '(normalizedName, displayName, priceCents) VALUES (?, ?, ?)',
          [key, normalizedName, priceCents],
        );
      }
    });
    this.storeDatabase.persist();
  }

  deleteSale(saleId) {
    if (!(Number.isInteger(saleId) && saleId > 0)) {
      throw new Error('La venta no es válida');
    }

    this.runInTransaction(() => {
      this.db.run('DELETE FROM sales WHERE id = ?', [saleId]);
      if (this.db.getRowsModified() !== 1) throw new Error('La venta ya no existe');
    });
    this.storeDatabase.persist();
  }

  /**
   * Renombra o cambia el precio de un producto recordado. Si el nuevo nombre
   * coincide con otro producto recordado, ambos se fusionan conservando el
   * precio editado.
   */
  updateRememberedProduct(currentNormalizedName, newName, newPriceCents) {
    const displayName = String(newName).trim();
    if (
      typeof currentNormalizedName !== 'string' ||
      currentNormalizedName.trim().length === 0
    ) {
      throw new Error('El producto no es válido');
    }
    if (displayName.length === 0) throw new Error('El nombre no puede estar vacío');
    if (!(Number.isInteger(newPriceCents) && newPriceCents > 0)) {
      throw new Error('El precio debe ser mayor que cero');
    }

    this.runInTransaction(() => {
      this.db.run(
        'DELETE FROM remembered_products WHERE normalizedName = ?',
        [currentNormalizedName],
      );
      if (this.db.getRowsModified() !== 1) throw new Error('El producto ya no existe');
      this.db.run(
        'INSERT OR REPLACE INTO remembered_products ' +
          '(normalizedName, displayName, priceCents) VALUES (?, ?, ?)',
        [rememberedProductKey(displayName), displayName, newPriceCents],
      );
    });
    this.storeDatabase.persist();
  }
}

module.exports = { StoreRepository };
