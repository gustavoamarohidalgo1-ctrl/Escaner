package com.gustavo.escaner

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gustavo.escaner.data.AppDatabase
import com.gustavo.escaner.data.StoreRepository
import com.gustavo.escaner.ui.StoreViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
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
class ManualSaleAndDeletionFlowTest {
    private lateinit var database: AppDatabase
    private lateinit var repository: StoreRepository
    private lateinit var viewModelStore: ViewModelStore
    private lateinit var viewModel: StoreViewModel

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repository = StoreRepository(database)
        viewModelStore = ViewModelStore()
        viewModel = ViewModelProvider(
            viewModelStore,
            StoreViewModel.factory(repository),
        )[StoreViewModel::class.java]
    }

    @After
    fun tearDown() = runBlocking {
        viewModelStore.clear()
        delay(50)
        database.close()
    }

    @Test
    fun doubleManualSave_isSavedOnceAsOneUnit() = runBlocking {
        viewModel.openManualSaleEntry()
        assertTrue(viewModel.manualSaleEntryOpen.value)

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            viewModel.saveManualSale(name = "   Recarga telefónica   ", priceCents = 1_250)
            viewModel.saveManualSale(name = "Recarga duplicada", priceCents = 9_999)
        }

        val savedSale = withTimeout(5_000) {
            viewModel.dailySummary.filter { it.sales.size == 1 }.first().sales.single()
        }
        withTimeout(5_000) {
            viewModel.isSavingManualSale.filter { saving -> !saving }.first()
        }

        assertFalse(viewModel.manualSaleEntryOpen.value)
        assertTrue(repository.observeProducts().first().isEmpty())
        assertEquals(1_250L, savedSale.sale.totalCents)
        assertEquals(1, savedSale.items.single().quantity)
        assertEquals("Recarga telefónica", savedSale.items.single().productName)
        assertEquals(1_250L, savedSale.items.single().unitPriceCents)
        assertEquals("", savedSale.items.single().barcode)
        assertEquals(
            1,
            repository.observeSalesBetween(0, Long.MAX_VALUE).first().size,
        )
    }

    @Test
    fun deleteSale_removesOnlySelectedSale_andRejectsASecondConcurrentDeletion() = runBlocking {
        repository.saveManualSale(productName = "Venta para eliminar", priceCents = 425)
        repository.saveManualSale(productName = "Venta que permanece", priceCents = 875)
        val initialSales = withTimeout(5_000) {
            viewModel.dailySummary.filter { it.sales.size == 2 }.first().sales
        }
        val saleToDelete = initialSales.single {
            it.items.single().productName == "Venta para eliminar"
        }
        val saleToKeep = initialSales.single {
            it.items.single().productName == "Venta que permanece"
        }

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            viewModel.deleteSale(saleToDelete.sale.id)
            assertEquals(saleToDelete.sale.id, viewModel.deletingSaleId.value)
            viewModel.deleteSale(saleToKeep.sale.id)
        }

        val remainingSales = withTimeout(5_000) {
            viewModel.dailySummary.filter { sales ->
                sales.sales.size == 1 && sales.sales.single().sale.id == saleToKeep.sale.id
            }.first().sales
        }
        withTimeout(5_000) {
            viewModel.deletingSaleId.filter { saleId -> saleId == null }.first()
        }

        assertEquals(listOf(saleToKeep), remainingSales)
        assertNull(viewModel.deletingSaleId.value)
    }

    @Test
    fun failedManualSave_keepsFormOpenAndDoesNotCreatePartialSale() = runBlocking {
        database.openHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER reject_manual_sale
            BEFORE INSERT ON sale_items
            BEGIN
                SELECT RAISE(ABORT, 'forced manual sale failure');
            END
            """.trimIndent(),
        )
        viewModel.openManualSaleEntry()

        viewModel.saveManualSale(name = "Venta que debe conservarse", priceCents = 725)

        val failureMessage = withTimeout(5_000) {
            viewModel.messages.filter { it.startsWith("No se pudo guardar la venta") }.first()
        }
        withTimeout(5_000) {
            viewModel.isSavingManualSale.filter { saving -> !saving }.first()
        }

        assertTrue(failureMessage.contains("inténtalo otra vez"))
        assertTrue(viewModel.manualSaleEntryOpen.value)
        assertTrue(repository.observeSalesBetween(0, Long.MAX_VALUE).first().isEmpty())
    }

    @Test
    fun failedDelete_clearsBusyStateAndPreservesCompleteSale() = runBlocking {
        repository.saveManualSale(productName = "Venta protegida", priceCents = 1_100)
        val originalSale = withTimeout(5_000) {
            viewModel.dailySummary.filter { it.sales.size == 1 }.first().sales.single()
        }
        database.openHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER reject_sale_delete
            BEFORE DELETE ON sales
            BEGIN
                SELECT RAISE(ABORT, 'forced sale deletion failure');
            END
            """.trimIndent(),
        )

        viewModel.deleteSale(originalSale.sale.id)

        val failureMessage = withTimeout(5_000) {
            viewModel.messages.filter { it.startsWith("No se pudo eliminar la venta") }.first()
        }
        withTimeout(5_000) {
            viewModel.deletingSaleId.filter { saleId -> saleId == null }.first()
        }

        assertTrue(failureMessage.contains("no se borró ningún dato"))
        assertNull(viewModel.deletingSaleId.value)
        assertEquals(
            listOf(originalSale),
            repository.observeSalesBetween(0, Long.MAX_VALUE).first(),
        )
    }

    @Test
    fun currentDailySalesSnapshotReadsEveryCommittedChangeImmediately() = runBlocking {
        repository.saveManualSale(productName = "Primera venta", priceCents = 300)
        val firstSnapshot = viewModel.loadCurrentDailySales()
        val firstSale = firstSnapshot.sales.single()
        assertEquals("Primera venta", firstSale.items.single().productName)

        repository.saveManualSale(productName = "Segunda venta", priceCents = 700)
        val secondSnapshot = viewModel.loadCurrentDailySales()
        assertEquals(
            setOf("Primera venta", "Segunda venta"),
            secondSnapshot.sales.map { sale -> sale.items.single().productName }.toSet(),
        )

        repository.deleteSale(firstSale.sale.id)
        val snapshotAfterDeletion = viewModel.loadCurrentDailySales()
        assertEquals(
            listOf("Segunda venta"),
            snapshotAfterDeletion.sales.map { sale -> sale.items.single().productName },
        )
    }
}
