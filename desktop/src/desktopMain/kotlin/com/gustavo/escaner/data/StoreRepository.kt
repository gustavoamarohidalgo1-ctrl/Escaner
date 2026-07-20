package com.gustavo.escaner.data

import androidx.room.exclusiveTransaction
import androidx.room.useWriterConnection
import com.gustavo.escaner.model.CartLine
import com.gustavo.escaner.model.Product
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class StoreRepository internal constructor(
    private val database: AppDatabase,
    private val productWarmUpLoader: suspend StoreDao.() -> List<ProductEntity>,
) {
    constructor(database: AppDatabase) : this(
        database = database,
        productWarmUpLoader = { getAllProducts() },
    )

    private val dao = database.storeDao()
    @Volatile
    private var productCache = ConcurrentHashMap<String, Product>()

    private val productMutationMutex = Mutex()
    private val productWarmUpMutex = Mutex()
    private val saleMutationMutex = Mutex()

    // Solo se lee o modifica bajo productMutationMutex.
    private var productMutationGeneration = 0L

    @Volatile
    private var productCacheIsComplete = false

    suspend fun warmUpProducts() {
        if (productCacheIsComplete) return

        productWarmUpMutex.withLock warmUpLock@{
            while (!productCacheIsComplete) {
                val generationBeforeLoad = productMutationMutex.withLock mutationLock@{
                    if (productCacheIsComplete) return@mutationLock null
                    productMutationGeneration
                } ?: return@warmUpLock

                // Room y la conversión pueden tardar con catálogos grandes. Ninguna de las
                // dos mantiene bloqueados los registros, ediciones, eliminaciones o lookups.
                val entities = productWarmUpLoader(dao)
                val loadedProducts = ConcurrentHashMap<String, Product>(entities.size)
                entities.forEach { entity ->
                    val product = entity.toModel()
                    loadedProducts[product.barcode] = product
                }

                val snapshotAccepted = productMutationMutex.withLock {
                    when {
                        productCacheIsComplete -> true
                        productMutationGeneration != generationBeforeLoad -> false
                        else -> {
                            // Un snapshot tardío no debe borrar productos que un lookup ya
                            // validó y almacenó mientras la precarga estaba en curso. Las
                            // eliminaciones hechas por el repositorio incrementan la generación,
                            // por lo que sus entradas ya habrán sido retiradas antes de este merge.
                            loadedProducts.putAll(productCache)
                            productCache = loadedProducts
                            productCacheIsComplete = true
                            true
                        }
                    }
                }
                if (snapshotAccepted) return@warmUpLock
                // Hubo una mutación mientras se leía el snapshot. Se descarta y se vuelve a
                // leer para no reintroducir un producto eliminado ni pisar uno actualizado.
            }
        }
    }

    suspend fun findProduct(barcode: String): Product? {
        productCache[barcode]?.let { return it }
        if (productCacheIsComplete) return productCache[barcode]

        while (true) {
            var cachedProduct: Product? = null
            var cacheWasComplete = false
            val generationBeforeQuery = productMutationMutex.withLock {
                cachedProduct = productCache[barcode]
                cacheWasComplete = productCacheIsComplete
                productMutationGeneration
            }
            cachedProduct?.let { return it }
            if (cacheWasComplete) return null

            val queriedProduct = dao.findProduct(barcode)?.toModel()
            var resolvedProduct = queriedProduct
            var retryQuery = false

            productMutationMutex.withLock {
                val currentProduct = productCache[barcode]
                when {
                    currentProduct != null -> resolvedProduct = currentProduct
                    productCacheIsComplete -> resolvedProduct = null
                    productMutationGeneration != generationBeforeQuery -> retryQuery = true
                    queriedProduct != null -> {
                        val existingProduct = productCache.putIfAbsent(barcode, queriedProduct)
                        resolvedProduct = existingProduct ?: queriedProduct
                    }
                }
            }

            if (!retryQuery) return resolvedProduct
        }
    }

    fun observeProducts(): Flow<List<Product>> = dao.observeProducts()
        .map { entities -> entities.map { entity -> entity.toModel() } }
        .flowOn(Dispatchers.Default)

    suspend fun registerProduct(product: Product) {
        product.requireValid()
        productMutationMutex.withLock {
            dao.insertProduct(product.toEntity())
            productCache[product.barcode] = product
            productMutationGeneration += 1
        }
    }

    suspend fun updateProduct(product: Product) {
        product.requireValid()
        productMutationMutex.withLock {
            val updatedRows = dao.updateProduct(
                barcode = product.barcode,
                name = product.name,
                priceCents = product.priceCents,
            )
            check(updatedRows == 1) { "El producto ya no existe" }
            productCache[product.barcode] = product
            productMutationGeneration += 1
        }
    }

    suspend fun deleteProduct(barcode: String) {
        require(barcode.isNotBlank()) { "El código no puede estar vacío" }
        productMutationMutex.withLock {
            val deletedRows = dao.deleteProduct(barcode)
            check(deletedRows == 1) { "El producto ya no existe" }
            productCache.remove(barcode)
            productMutationGeneration += 1
        }
    }

    fun observeRememberedProducts(): Flow<List<RememberedProductEntity>> =
        dao.observeRememberedProducts()
            .flowOn(Dispatchers.Default)

    /**
     * Renombra o cambia el precio de un producto recordado. Si el nuevo nombre coincide
     * con otro producto recordado, ambos se fusionan conservando el precio editado.
     */
    suspend fun updateRememberedProduct(
        currentNormalizedName: String,
        newName: String,
        newPriceCents: Long,
    ) {
        val displayName = newName.trim()
        require(currentNormalizedName.isNotBlank()) { "El producto no es válido" }
        require(displayName.isNotEmpty()) { "El nombre no puede estar vacío" }
        require(newPriceCents > 0) { "El precio debe ser mayor que cero" }

        saleMutationMutex.withLock {
            database.withTransaction {
                val deletedRows = dao.deleteRememberedProduct(currentNormalizedName)
                check(deletedRows == 1) { "El producto ya no existe" }
                dao.upsertRememberedProduct(
                    RememberedProductEntity(
                        normalizedName = rememberedProductKey(displayName),
                        displayName = displayName,
                        priceCents = newPriceCents,
                    ),
                )
            }
        }
    }

    suspend fun saveSale(lines: List<CartLine>, createdAt: Long = System.currentTimeMillis()) {
        require(lines.isNotEmpty()) { "No se puede guardar una venta vacía" }

        saleMutationMutex.withLock {
            database.withTransaction {
                val totalCents = lines.sumOf(CartLine::subtotalCents)
                val saleId = dao.insertSale(
                    SaleEntity(
                        createdAt = createdAt,
                        totalCents = totalCents,
                    ),
                )
                dao.insertSaleItems(
                    lines.map { line ->
                        SaleItemEntity(
                            saleId = saleId,
                            barcode = line.product.barcode,
                            productName = line.product.name,
                            unitPriceCents = line.product.priceCents,
                            quantity = line.quantity,
                        )
                    },
                )
            }
        }
    }

    suspend fun deleteSale(saleId: Long) {
        require(saleId > 0) { "La venta no es válida" }

        saleMutationMutex.withLock {
            database.withTransaction {
                val deletedRows = dao.deleteSale(saleId)
                check(deletedRows == 1) { "La venta ya no existe" }
            }
        }
    }

    suspend fun saveManualSale(
        productName: String,
        priceCents: Long,
        createdAt: Long = System.currentTimeMillis(),
    ) {
        val normalizedName = productName.trim()
        require(normalizedName.isNotEmpty()) { "El nombre no puede estar vacío" }
        require(priceCents > 0) { "El precio debe ser mayor que cero" }

        saleMutationMutex.withLock {
            database.withTransaction {
                val saleId = dao.insertSale(
                    SaleEntity(
                        createdAt = createdAt,
                        totalCents = priceCents,
                    ),
                )
                dao.insertSaleItems(
                    listOf(
                        SaleItemEntity(
                            saleId = saleId,
                            barcode = "",
                            productName = normalizedName,
                            unitPriceCents = priceCents,
                            quantity = 1,
                        ),
                    ),
                )
                // Recuerda el producto para autocompletar el precio la próxima vez.
                // Conserva el primer nombre visible y actualiza siempre al último precio.
                val rememberedKey = rememberedProductKey(normalizedName)
                if (dao.findRememberedProduct(rememberedKey) != null) {
                    dao.updateRememberedProductPrice(rememberedKey, priceCents)
                } else {
                    dao.upsertRememberedProduct(
                        RememberedProductEntity(
                            normalizedName = rememberedKey,
                            displayName = normalizedName,
                            priceCents = priceCents,
                        ),
                    )
                }
            }
        }
    }

    fun observeSalesBetween(startInclusive: Long, endExclusive: Long): Flow<List<SaleWithItems>> =
        dao.observeSalesBetween(startInclusive, endExclusive)
            .map { sales -> sales.map { sale -> sale.sortedItems() } }
            .flowOn(Dispatchers.Default)

    suspend fun getSalesBetween(
        startInclusive: Long,
        endExclusive: Long,
    ): List<SaleWithItems> = withContext(Dispatchers.Default) {
        dao
            .getSalesBetween(startInclusive, endExclusive)
            .map { sale -> sale.sortedItems() }
    }

    private fun ProductEntity.toModel() = Product(
        barcode = barcode,
        name = name,
        priceCents = priceCents,
    )

    private fun Product.toEntity() = ProductEntity(
        barcode = barcode,
        name = name,
        priceCents = priceCents,
    )

    private fun Product.requireValid() {
        require(barcode.isNotBlank()) { "El código no puede estar vacío" }
        require(name.isNotBlank()) { "El nombre no puede estar vacío" }
        require(priceCents > 0) { "El precio debe ser mayor que cero" }
    }

    private fun SaleWithItems.sortedItems() = copy(
        items = items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.productName }),
    )
}

// Room KMP no expone androidx.room.withTransaction (esa extensión vive en room-ktx,
// solo Android). El equivalente KMP es useWriterConnection + exclusiveTransaction,
// que reproduce la semántica EXCLUSIVE de beginTransaction() de Room en Android.
// Esta envoltura privada deja los cuerpos de las funciones de arriba idénticos a Android.
private suspend fun <R> AppDatabase.withTransaction(block: suspend () -> R): R =
    useWriterConnection { transactor ->
        transactor.exclusiveTransaction {
            block()
        }
    }
