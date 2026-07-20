'use strict';

// Espejo de util/MoneyTest.kt y util/CentsInputFormatTest.kt.
const test = require('node:test');
const assert = require('node:assert/strict');
const { formatMoney, formatCentsForInput, parsePriceToCents } = require('../shared/money');

test('parsea coma y punto sin errores de punto flotante', () => {
  assert.equal(parsePriceToCents('3,50'), 350);
  assert.equal(parsePriceToCents('3.50'), 350);
  assert.equal(parsePriceToCents('1'), 100);
  assert.equal(parsePriceToCents('0.05'), 5);
});

test('rechaza precios inválidos o no positivos', () => {
  assert.equal(parsePriceToCents(''), null);
  assert.equal(parsePriceToCents('0'), null);
  assert.equal(parsePriceToCents('-2'), null);
  assert.equal(parsePriceToCents('3.555'), null);
  assert.equal(parsePriceToCents('abc'), null);
});

test('formatMoney produce el formato es-PE exacto', () => {
  assert.equal(formatMoney(350), 'S/ 3.50');
  assert.equal(formatMoney(100), 'S/ 1.00');
  assert.equal(formatMoney(5), 'S/ 0.05');
  assert.equal(formatMoney(0), 'S/ 0.00');
  assert.equal(formatMoney(-1), '-S/ 0.01');
  assert.equal(formatMoney(-123456), '-S/ 1,234.56');
  assert.equal(formatMoney(123456), 'S/ 1,234.56');
  assert.equal(formatMoney(99999999999), 'S/ 999,999,999.99');
});

test('el patrón de precio conserva prefijos y espaciados soportados', () => {
  assert.equal(parsePriceToCents(' S/ 3,50 '), 350);
  assert.equal(parsePriceToCents(' s/3.50'), 350);
  assert.equal(parsePriceToCents('999999999.99'), 99999999999);
  assert.equal(parsePriceToCents('1000000000.00'), null);
});

test('formatCentsForInput devuelve texto editable sin símbolo', () => {
  assert.equal(formatCentsForInput(350), '3.50');
  assert.equal(formatCentsForInput(100), '1.00');
  assert.equal(formatCentsForInput(5), '0.05');
});

test('la salida formateada se parsea de vuelta a los mismos céntimos', () => {
  for (const cents of [1, 5, 99, 100, 350, 123456, 99999999999]) {
    assert.equal(parsePriceToCents(formatCentsForInput(cents)), cents);
  }
});
