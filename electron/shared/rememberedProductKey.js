/*
 * Puerto de rememberedProductKey() (data/AppDatabase.kt). Módulo UMD: lo usan
 * el renderer, el proceso principal y las pruebas de Node.
 */
(function (root, factory) {
  if (typeof module === 'object' && module.exports) {
    module.exports = factory();
  } else {
    root.EscanerRememberedProductKey = factory();
  }
}(typeof self !== 'undefined' ? self : globalThis, function () {
  'use strict';

  // "\\s+" de java.util.regex sin UNICODE_CHARACTER_CLASS: solo espacios ASCII.
  const asciiWhitespace = /[ \t\n\x0B\f\r]+/g;

  /** Clave de comparación: recorta espacios, colapsa repetidos e ignora mayúsculas. */
  function rememberedProductKey(rawName) {
    return String(rawName).trim().replace(asciiWhitespace, ' ').toLowerCase();
  }

  return { rememberedProductKey };
}));
