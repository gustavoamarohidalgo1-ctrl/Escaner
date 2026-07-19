package com.gustavo.escaner.model

data class Product(
    val barcode: String,
    val name: String,
    val priceCents: Long,
)

data class CartLine(
    val product: Product,
    val quantity: Int,
) {
    val subtotalCents: Long
        get() = product.priceCents * quantity
}

