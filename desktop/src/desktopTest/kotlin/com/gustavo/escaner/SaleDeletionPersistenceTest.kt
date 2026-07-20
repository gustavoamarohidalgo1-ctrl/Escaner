package com.gustavo.escaner

import androidx.room.Room
import androidx.room.useReaderConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.gustavo.escaner.data.AppDatabase
import com.gustavo.escaner.data.StoreRepository
import com.gustavo.escaner.model.CartLine
import com.gustavo.escaner.model.Product
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class SaleDeletionPersistenceTest {
    private lateinit var testDir: File
    private lateinit var databaseName: String
    private var database: AppDatabase? = null

    @Before
    fun setUp() {
        testDir = Files.createTempDirectory("sale-deletion-test").toFile()
        databaseName = "sale-deletion-${UUID.randomUUID()}.db"
    }

    @After
    fun tearDown() {
        closeDatabase()
        deleteDatabaseFiles()
        testDir.deleteRecursively()
    }

    @Test
    fun deletingExactSale_cascadesItsItemsAndPreservesCatalogAndOtherSaleAfterReopen() =
        runBlocking {
            val milk = Product(
                barcode = "7759000000001",
                name = "Leche",
                priceCents = 450,
            )
            val bread = Product(
                barcode = "7759000000002",
                name = "Pan",
                priceCents = 250,
            )
            val repository = StoreRepository(openDatabase())
            repository.registerProduct(milk)
            repository.registerProduct(bread)
            repository.saveSale(
                lines = listOf(
                    CartLine(product = milk, quantity = 2),
                    CartLine(product = bread, quantity = 1),
                ),
                createdAt = SALE_TO_DELETE_TIME,
            )
            repository.saveSale(
                lines = listOf(CartLine(product = bread, quantity = 3)),
                createdAt = SALE_TO_KEEP_TIME,
            )

            val salesBeforeDeletion = repository.observeSalesBetween(0, END_TIME).first()
            val saleToDelete = salesBeforeDeletion.single {
                it.sale.createdAt == SALE_TO_DELETE_TIME
            }
            val saleToKeep = salesBeforeDeletion.single {
                it.sale.createdAt == SALE_TO_KEEP_TIME
            }
            assertEquals(2, saleToDelete.items.size)

            repository.deleteSale(saleToDelete.sale.id)

            val salesAfterDeletion = repository.observeSalesBetween(0, END_TIME).first()
            assertEquals(listOf(saleToKeep), salesAfterDeletion)
            assertEquals(0L, countRows("sale_items", "saleId", saleToDelete.sale.id))
            assertEquals(1L, countRows("sales"))
            assertEquals(2L, countRows("products"))

            closeDatabase()
            val reopenedRepository = StoreRepository(openDatabase())
            reopenedRepository.warmUpProducts()

            assertEquals(milk, reopenedRepository.findProduct(milk.barcode))
            assertEquals(bread, reopenedRepository.findProduct(bread.barcode))
            assertEquals(
                listOf(saleToKeep),
                reopenedRepository.observeSalesBetween(0, END_TIME).first(),
            )
            assertEquals(0L, countRows("sale_items", "saleId", saleToDelete.sale.id))
            assertEquals(1L, countRows("sale_items", "saleId", saleToKeep.sale.id))
        }

    @Test
    fun savingManualSale_createsCompleteSingleItemSaleWithoutCreatingCatalogProduct() =
        runBlocking {
            val repository = StoreRepository(openDatabase())

            repository.saveManualSale(
                productName = "  Servicio de recarga  ",
                priceCents = 1_275,
                createdAt = SALE_TO_DELETE_TIME,
            )

            val manualSale = repository.observeSalesBetween(0, END_TIME).first().single()
            val manualItem = manualSale.items.single()
            assertEquals(SALE_TO_DELETE_TIME, manualSale.sale.createdAt)
            assertEquals(1_275L, manualSale.sale.totalCents)
            assertEquals("Servicio de recarga", manualItem.productName)
            assertEquals(1_275L, manualItem.unitPriceCents)
            assertEquals(1, manualItem.quantity)
            assertEquals("", manualItem.barcode)
            assertEquals(0L, countRows("products"))

            closeDatabase()
            val reopenedRepository = StoreRepository(openDatabase())

            assertEquals(
                listOf(manualSale),
                reopenedRepository.observeSalesBetween(0, END_TIME).first(),
            )
            assertEquals(0L, countRows("products"))
        }

    private fun openDatabase(): AppDatabase = Room
        .databaseBuilder<AppDatabase>(File(testDir, databaseName).absolutePath)
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build().also { database = it }

    private fun closeDatabase() {
        database?.close()
        database = null
    }

    private fun deleteDatabaseFiles() {
        val dbFile = File(testDir, databaseName)
        listOf(dbFile, File("$dbFile-wal"), File("$dbFile-shm")).forEach { it.delete() }
    }

    private suspend fun countRows(
        table: String,
        column: String? = null,
        value: Long? = null,
    ): Long {
        val query = if (column == null) {
            "SELECT COUNT(*) FROM $table"
        } else {
            "SELECT COUNT(*) FROM $table WHERE $column = ?"
        }
        return checkNotNull(database).useReaderConnection { connection ->
            connection.usePrepared(query) { statement ->
                if (column != null) statement.bindLong(1, checkNotNull(value))
                check(statement.step())
                statement.getLong(0)
            }
        }
    }

    private companion object {
        const val SALE_TO_DELETE_TIME = 1_000L
        const val SALE_TO_KEEP_TIME = 2_000L
        const val END_TIME = 3_000L
    }
}
