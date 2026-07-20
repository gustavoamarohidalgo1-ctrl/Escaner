/*
 * Puerto de util/Money.kt: formato monetario es-PE (PEN) y parseo de precios
 * sin usar Double en el camino de entrada. Módulo UMD: lo usan el renderer
 * (window.EscanerMoney) y las pruebas de Node (require).
 */
(function (root, factory) {
  if (typeof module === 'object' && module.exports) {
    module.exports = factory();
  } else {
    root.EscanerMoney = factory();
  }
}(typeof self !== 'undefined' ? self : globalThis, function () {
  'use strict';

  // NumberFormat.getCurrencyInstance("es-PE") con 2 decimales fijos, igual que Money.kt.
  const currencyFormatter = new Intl.NumberFormat('es-PE', {
    style: 'currency',
    currency: 'PEN',
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  });

  // Misma expresión que Money.kt: ^\d{1,9}([.,]\d{0,2})?$
  const validPricePattern = /^\d{1,9}([.,]\d{0,2})?$/;

  function formatMoney(cents) {
    // ICU separa el símbolo con un espacio duro (U+00A0) y java.text con un
    // espacio ASCII; se normaliza para que el texto sea idéntico al de Kotlin.
    return currencyFormatter.format(Number(cents) / 100).replace(/ /g, ' ');
  }

  /** Devuelve el precio como texto editable sin símbolo (por ejemplo 350 → "3.50"). */
  function formatCentsForInput(cents) {
    const value = BigInt(cents);
    const negative = value < 0n;
    const absolute = negative ? -value : value;
    const units = absolute / 100n;
    const fraction = String(absolute % 100n).padStart(2, '0');
    return `${negative ? '-' : ''}${units}.${fraction}`;
  }

  /**
   * Acepta precios como 3,50 o 3.50 y los transforma a céntimos sin usar Double.
   * Devuelve null cuando el texto no es un precio válido mayor que cero.
   */
  function parsePriceToCents(input) {
    if (typeof input !== 'string') return null;
    const compact = input
      .trim()
      .replace(/s\//gi, '')
      .replace(/ /g, '');

    if (compact.length === 0) return null;
    if (!validPricePattern.test(compact)) return null;

    const [unitsPart, fractionPart = ''] = compact.replace(',', '.').split('.');
    const cents = BigInt(unitsPart) * 100n +
      BigInt((fractionPart + '00').slice(0, 2));
    if (cents <= 0n) return null;
    return Number(cents);
  }

  return { formatMoney, formatCentsForInput, parsePriceToCents };
}));
