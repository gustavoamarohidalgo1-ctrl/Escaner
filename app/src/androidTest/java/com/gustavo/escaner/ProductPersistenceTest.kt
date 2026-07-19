package com.gustavo.escaner

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gustavo.escaner.data.AppDatabase
import com.gustavo.escaner.data.StoreRepository
import com.gustavo.escaner.model.CartLine
import com.gustavo.escaner.model.Product
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProductPersistenceTest {
    private lateinit var context: Context
    private lateinit var databaseName: String
    private var database: AppDatabase? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        databaseName = "product-persistence-${UUID.randomUUID()}.db"
    }

    @After
    fun tearDown() {
        database?.close()
        database = null
        context.deleteDatabase(databaseName)
    }

    @Test
    fun registeredProduct_survivesDatabaseCloseAndCacheRebuild() = runBlocking {
        val product = Product(
            barcode = "7751234567890",
            name = "Leche entera",
            priceCents = 450,
        )

        val firstDatabase = openDatabase()
        StoreRepository(firstDatabase).registerProduct(product)
        closeDatabase()

        val reopenedRepository = StoreRepository(openDatabase())
        reopenedRepository.warmUpProducts()

        assertEquals(product, reopenedRepository.findProduct(product.barcode))
    }

    @Test
    fun duplicateBarcode_doesNotSilentlyEditPersistedProduct() = runBlocking {
        val original = Product(
            barcode = "7750000000014",
            name = "Producto original",
            priceCents = 300,
        )
        val attemptedReplacement = original.copy(
            name = "Nombre cambiado",
            priceCents = 999,
        )
        val repository = StoreRepository(openDatabase())
        repository.registerProduct(original)

        var insertionFailure: Throwable? = null
        try {
            repository.registerProduct(attemptedReplacement)
        } catch (failure: Exception) {
            insertionFailure = failure
        }

        assertNotNull("El código duplicado debe ser rechazado", insertionFailure)
        closeDatabase()

        val reopenedRepository = StoreRepository(openDatabase())
        assertEquals(original, reopenedRepository.findProduct(original.barcode))
    }

    @Test
    fun editedProduct_survivesReopen_withoutChangingHistoricalSale() = runBlocking {
        val original = Product(
            barcode = "7751111111111",
            name = "Galleta original",
            priceCents = 150,
        )
        val edited = original.copy(
            name = "Galleta familiar",
            priceCents = 230,
        )
        val repository = StoreRepository(openDatabase())
        repository.registerProduct(original)
        repository.warmUpProducts()
        repository.saveSale(
            lines = listOf(CartLine(product = original, quantity = 1)),
            createdAt = 1_000,
        )

        repository.updateProduct(edited)

        assertEquals(edited, repository.findProduct(original.barcode))
        repository.saveSale(
            lines = listOf(CartLine(product = edited, quantity = 1)),
            createdAt = 2_000,
        )
        val salesBeforeReopen = repository.observeSalesBetween(0, 3_000).first()
        assertEquals("Galleta familiar", salesBeforeReopen[0].items.single().productName)
        assertEquals(230L, salesBeforeReopen[0].items.single().unitPriceCents)
        assertEquals("Galleta original", salesBeforeReopen[1].items.single().productName)
        assertEquals(150L, salesBeforeReopen[1].items.single().unitPriceCents)

        closeDatabase()
        val reopenedRepository = StoreRepository(openDatabase())
        reopenedRepository.warmUpProducts()

        assertEquals(edited, reopenedRepository.findProduct(original.barcode))
        val salesAfterReopen = reopenedRepository.observeSalesBetween(0, 3_000).first()
        assertEquals(salesBeforeReopen, salesAfterReopen)
    }

    @Test
    fun editingUnknownBarcode_failsWithoutCreatingAProduct() = runBlocking {
        val repository = StoreRepository(openDatabase())
        val unknown = Product(
            barcode = "7752222222222",
            name = "No debe crearse",
            priceCents = 999,
        )

        var updateFailure: Throwable? = null
        try {
            repository.updateProduct(unknown)
        } catch (failure: Exception) {
            updateFailure = failure
        }

        assertNotNull("Editar nunca debe insertar un código nuevo", updateFailure)
        assertNull(repository.findProduct(unknown.barcode))
    }

    private fun openDatabase(): AppDatabase = Room.databaseBuilder(
        context,
        AppDatabase::class.java,
        databaseName,
    ).build().also { database = it }

    private fun closeDatabase() {
        database?.close()
        database = null
    }
}
