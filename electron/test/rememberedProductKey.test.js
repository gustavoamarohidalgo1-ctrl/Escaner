'use strict';

// Espejo de data/RememberedProductKeyTest.kt.
const test = require('node:test');
const assert = require('node:assert/strict');
const { rememberedProductKey } = require('../shared/rememberedProductKey');

test('ignora mayúsculas y espacios alrededor o repetidos', () => {
  assert.equal(
    rememberedProductKey('Inca Kola 500ml'),
    rememberedProductKey('  inca   kola 500ml '),
  );
});

test('conserva espacios internos simples y tildes', () => {
  assert.equal(rememberedProductKey('  Pan  Francés '), 'pan francés');
});

test('un nombre vacío produce una clave vacía', () => {
  assert.equal(rememberedProductKey('   '), '');
});
