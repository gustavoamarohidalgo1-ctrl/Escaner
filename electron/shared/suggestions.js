/*
 * Puerto de ui/RememberedSuggestions.kt: sugerencias de productos recordados
 * mientras se escribe el nombre. Módulo UMD (window.EscanerSuggestions).
 */
(function (root, factory) {
  if (typeof module === 'object' && module.exports) {
    module.exports = factory(require('./rememberedProductKey'));
  } else {
    root.EscanerSuggestions = factory(root.EscanerRememberedProductKey);
  }
}(typeof self !== 'undefined' ? self : globalThis, function (remembered) {
  'use strict';

  const SuggestionMinQueryLength = 3;
  const SuggestionLimit = 4;

  /**
   * A partir de 3 caracteres (ignorando mayúsculas y espacios repetidos) devuelve
   * primero los productos que empiezan con lo escrito y luego los que lo contienen.
   * El producto que ya coincide exactamente no se sugiere. La lista de entrada ya
   * viene ordenada alfabéticamente desde la base de datos, y ese orden se conserva.
   */
  function suggestedRememberedProducts(query, products) {
    const key = remembered.rememberedProductKey(query);
    if (key.length < SuggestionMinQueryLength) return [];

    const prefixMatches = [];
    const containingMatches = [];
    for (const product of products) {
      if (product.normalizedName !== key && product.normalizedName.includes(key)) {
        if (product.normalizedName.startsWith(key)) {
          prefixMatches.push(product);
        } else {
          containingMatches.push(product);
        }
      }
    }

    return prefixMatches.concat(containingMatches).slice(0, SuggestionLimit);
  }

  return { suggestedRememberedProducts };
}));
