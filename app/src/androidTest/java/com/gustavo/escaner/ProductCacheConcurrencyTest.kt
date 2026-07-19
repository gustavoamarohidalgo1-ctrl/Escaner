package com.gustavo.escaner

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gustavo.escaner.data.AppDatabase
import com.gustavo.escaner.data.ProductEntity
import com.gustavo.escaner.data.StoreRepository
import com.gustavo.escaner.model.Product
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProductCacheConcurrencyTest {
    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun firstLookup_finishesWhileWarmUpLoaderIsSuspended() = runBlocking {
        val expected = Product(
            barcode = "7750000001011",
            name = "Lectura inmediata",
            priceCents = 350,
        )
        database.storeDao().insertProduct(expected.toEntity())

        val warmUpStarted = CompletableDeferred<Unit>()
        val releaseWarmUp = CompletableDeferred<Unit>()
        val repository = StoreRepository(
            database = database,
            productWarmUpLoader = {
                warmUpStarted.complete(Unit)
                releaseWarmUp.await()
                getAllProducts()
            },
        )

        val warmUpJob = launch(Dispatchers.Default) {
            repository.warmUpProducts()
        }
        withTimeout(TEST_TIMEOUT_MILLIS) { warmUpStarted.await() }
        assertFalse(warmUpJob.isCompleted)

        val found = withTimeout(TEST_TIMEOUT_MILLIS) {
            repository.findProduct(expected.barcode)
        }
        assertEquals(expected, found)
        assertFalse(warmUpJob.isCompleted)

        releaseWarmUp.complete(Unit)
        withTimeout(TEST_TIMEOUT_MILLIS) { warmUpJob.join() }
        assertEquals(expected, repository.findProduct(expected.barcode))
    }

    @Test
    fun warmUp_keepsLearnedProductWhenDatabaseUpdateFails() = runBlocking {
        val expected = Product(
            barcode = "7750000001059",
            name = "Producto ya aprendido",
            priceCents = 525,
        )
        database.storeDao().insertProduct(expected.toEntity())

        val warmUpStarted = CompletableDeferred<Unit>()
        val releaseWarmUp = CompletableDeferred<Unit>()
        val repository = StoreRepository(
            database = database,
            productWarmUpLoader = {
                warmUpStarted.complete(Unit)
                releaseWarmUp.await()
                getAllProducts()
            },
        )
        val warmUpJob = launch(Dispatchers.Default) {
            repository.warmUpProducts()
        }
        withTimeout(TEST_TIMEOUT_MILLIS) { warmUpStarted.await() }

        assertEquals(expected, repository.findProduct(expected.barcode))
        database.openHelper.writableDatabase.execSQL(
            "DELETE FROM products WHERE barcode = ?",
            arrayOf(expected.barcode),
        )
        val updateFailure = runCatching {
            repository.updateProduct(
                expected.copy(name = "No debe reemplazar la caché", priceCents = 999),
            )
        }.exceptionOrNull()
        assertTrue(updateFailure is IllegalStateException)

        releaseWarmUp.complete(Unit)
        withTimeout(TEST_TIMEOUT_MILLIS) { warmUpJob.join() }

        assertEquals(expected, repository.findProduct(expected.barcode))
    }

    @Test
    fun warmUp_retriesStaleSnapshotAfterRegisterUpdateAndDelete() = runBlocking {
        val productToUpdate = Product(
            barcode = "7750000001028",
            name = "Nombre anterior",
            priceCents = 100,
        )
        val productToDelete = Product(
            barcode = "7750000001035",
            name = "Producto eliminado",
            priceCents = 200,
        )
        database.storeDao().insertProduct(productToUpdate.toEntity())
        database.storeDao().insertProduct(productToDelete.toEntity())

        val firstSnapshotCaptured = CompletableDeferred<Unit>()
        val releaseFirstSnapshot = CompletableDeferred<Unit>()
        val loaderCalls = AtomicInteger(0)
        val repository = StoreRepository(
            database = database,
            productWarmUpLoader = {
                val snapshot = getAllProducts()
                if (loaderCalls.getAndIncrement() == 0) {
                    firstSnapshotCaptured.complete(Unit)
                    releaseFirstSnapshot.await()
                }
                snapshot
            },
        )
        val registered = Product(
            barcode = "7750000001042",
            name = "Producto registrado",
            priceCents = 300,
        )
        val updated = productToUpdate.copy(
            name = "Nombre actualizado",
            priceCents = 450,
        )

        val warmUpJob = launch(Dispatchers.Default) {
            repository.warmUpProducts()
        }
        withTimeout(TEST_TIMEOUT_MILLIS) { firstSnapshotCaptured.await() }
        assertFalse(warmUpJob.isCompleted)

        try {
            withTimeout(TEST_TIMEOUT_MILLIS) {
                repository.registerProduct(registered)
                repository.updateProduct(updated)
                repository.deleteProduct(productToDelete.barcode)
            }
        } finally {
            releaseFirstSnapshot.complete(Unit)
        }
        withTimeout(TEST_TIMEOUT_MILLIS) { warmUpJob.join() }

        assertTrue("La precarga debe descartar y repetir el snapshot obsoleto", loaderCalls.get() >= 2)
        assertEquals(registered, repository.findProduct(registered.barcode))
        assertEquals(updated, repository.findProduct(updated.barcode))
        assertNull(repository.findProduct(productToDelete.barcode))

        val persistedProducts = database.storeDao()
            .getAllProducts()
            .associate { entity -> entity.barcode to entity.toModel() }
        assertEquals(
            mapOf(
                registered.barcode to registered,
                updated.barcode to updated,
            ),
            persistedProducts,
        )
    }

    private fun Product.toEntity() = ProductEntity(
        barcode = barcode,
        name = name,
        priceCents = priceCents,
    )

    private fun ProductEntity.toModel() = Product(
        barcode = barcode,
        name = name,
        priceCents = priceCents,
    )

    private companion object {
        const val TEST_TIMEOUT_MILLIS = 5_000L
    }
}
