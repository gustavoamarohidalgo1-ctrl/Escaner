package com.gustavo.escaner.ui

import com.gustavo.escaner.data.RememberedProductEntity
import com.gustavo.escaner.data.rememberedProductKey

private const val SuggestionMinQueryLength = 3
private const val SuggestionLimit = 4

/**
 * Sugerencias mientras se escribe el nombre de un producto: a partir de 3 caracteres
 * (ignorando mayúsculas y espacios repetidos) devuelve primero los productos que
 * empiezan con lo escrito y luego los que lo contienen. El producto que ya coincide
 * exactamente con lo escrito no se sugiere. La lista de entrada ya viene ordenada
 * alfabéticamente desde la base de datos, y ese orden se conserva.
 */
internal fun suggestedRememberedProducts(
    query: String,
    products: List<RememberedProductEntity>,
): List<RememberedProductEntity> {
    val key = rememberedProductKey(query)
    if (key.length < SuggestionMinQueryLength) return emptyList()

    val (prefixMatches, containingMatches) = products
        .asSequence()
        .filter { it.normalizedName != key && key in it.normalizedName }
        .partition { it.normalizedName.startsWith(key) }

    return (prefixMatches + containingMatches).take(SuggestionLimit)
}
