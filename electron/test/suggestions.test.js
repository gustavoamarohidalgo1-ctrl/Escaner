'use strict';

// Espejo de ui/RememberedSuggestionsTest.kt.
const test = require('node:test');
const assert = require('node:assert/strict');
const { suggestedRememberedProducts } = require('../shared/suggestions');
const { rememberedProductKey } = require('../shared/rememberedProductKey');

function remembered(name, priceCents) {
  return {
    normalizedName: rememberedProductKey(name),
    displayName: name,
    priceCents,
  };
}

const catalog = [
  remembered('Agua mineral', 200),
  remembered('Galleta Oreo', 150),
  remembered('Gaseosa Inca Kola', 350),
  remembered('Gaseosa Pepsi', 350),
  remembered('Pan francés', 100),
  remembered('Yogurt', 250),
];

function names(suggestions) {
  return suggestions.map((suggestion) => suggestion.displayName);
}

test('no devuelve nada por debajo de tres letras', () => {
  assert.deepEqual(suggestedRememberedProducts('', catalog), []);
  assert.deepEqual(suggestedRememberedProducts('ga', catalog), []);
});

test('coincide ignorando mayúsculas y espacios extra', () => {
  assert.deepEqual(
    names(suggestedRememberedProducts('  GAS ', catalog)),
    ['Gaseosa Inca Kola', 'Gaseosa Pepsi'],
  );
});

test('las coincidencias de prefijo van antes que las de contenido', () => {
  const bakery = [
    remembered('Empanada', 300),
    remembered('Pan de molde', 450),
    remembered('Pan francés', 100),
  ];
  assert.deepEqual(
    names(suggestedRememberedProducts('pan', bakery)),
    ['Pan de molde', 'Pan francés', 'Empanada'],
  );
});

test('coincide texto en medio del nombre', () => {
  assert.deepEqual(
    names(suggestedRememberedProducts('kola', catalog)),
    ['Gaseosa Inca Kola'],
  );
});

test('la coincidencia exacta no se sugiere', () => {
  assert.deepEqual(suggestedRememberedProducts('Yogurt', catalog), []);
});

test('nunca sugiere más de cuatro productos', () => {
  const bigCatalog = Array.from({ length: 10 }, (_, index) =>
    remembered(`Pan sabor ${index + 1}`, 100));
  assert.equal(suggestedRememberedProducts('pan', bigCatalog).length, 4);
});
