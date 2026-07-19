package com.gustavo.escaner

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gustavo.escaner.data.AppDatabase
import com.gustavo.escaner.data.StoreRepository
import com.gustavo.escaner.model.CartLine
import com.gustavo.escaner.model.Product
import com.gustavo.escaner.ui.StoreViewModel
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalDayBoundaryTest {
    private lateinit var originalTimeZone: TimeZone
    private lateinit var database: AppDatabase
    private lateinit var repository: StoreRepository
    private lateinit var viewModelStore: ViewModelStore

    @Before
    fun setUp() {
        originalTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(LIMA_ZONE_ID))

        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repository = StoreRepository(database)
        viewModelStore = ViewModelStore()
    }

    @After
    fun tearDown() = runBlocking {
        viewModelStore.clear()
        delay(50)
        database.close()
        TimeZone.setDefault(originalTimeZone)
    }

    @Test
    fun dailySales_usesInclusiveStartAndExclusiveEndInLocalTime() = runBlocking {
        val zone = ZoneId.of(LIMA_ZONE_ID)
        val date = LocalDate.of(2031, 8, 20)
        val startInclusive = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val endExclusive = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val line = CartLine(
            product = Product(
                barcode = "7759876543210",
                name = "Producto de prueba",
                priceCents = 250,
            ),
            quantity = 1,
        )

        repository.saveSale(listOf(line), createdAt = startInclusive - 1)
        repository.saveSale(listOf(line), createdAt = startInclusive)
        repository.saveSale(listOf(line), createdAt = endExclusive - 1)
        repository.saveSale(listOf(line), createdAt = endExclusive)

        val viewModel = createViewModel(
            fakeNow = AtomicLong(startInclusive + 12 * 60 * 60 * 1_000L),
            zone = zone,
        )

        val sales = withTimeout(5_000) {
            viewModel.dailySummary.filter { it.sales.size == 2 }.first().sales
        }

        assertEquals(
            listOf(endExclusive - 1, startInclusive),
            sales.map { it.sale.createdAt },
        )
        assertEquals(500L, sales.sumOf { it.sale.totalCents })
    }

    @Test
    fun dailySales_switchesAutomaticallyAtMidnight_withoutDeletingOldSales() = runBlocking {
        val zone = ZoneId.of(LIMA_ZONE_ID)
        val firstDate = LocalDate.of(2030, 6, 10)
        val secondDate = firstDate.plusDays(1)
        val firstStart = firstDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val secondStart = secondDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val thirdStart = secondDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val line = CartLine(
            product = Product(
                barcode = "7753333333333",
                name = "Venta permanente",
                priceCents = 400,
            ),
            quantity = 1,
        )
        repository.saveSale(listOf(line), createdAt = firstStart + 1_000)
        repository.saveSale(listOf(line), createdAt = secondStart + 1_000)

        val fakeNow = AtomicLong(firstStart + 12 * 60 * 60 * 1_000L)
        val viewModel = createViewModel(
            fakeNow = fakeNow,
            zone = zone,
            maximumRefreshDelayMillis = 5,
        )

        val firstDaySales = withTimeout(5_000) {
            viewModel.dailySummary
                .filter {
                    it.date == firstDate &&
                        it.sales.singleOrNull()?.sale?.createdAt == firstStart + 1_000
                }
                .first()
        }
        assertEquals(firstDate, firstDaySales.date)
        assertEquals(400L, firstDaySales.sales.single().sale.totalCents)

        fakeNow.set(secondStart)

        val secondDaySales = withTimeout(5_000) {
            viewModel.dailySummary.filter {
                it.date == secondDate &&
                    it.sales.singleOrNull()?.sale?.createdAt == secondStart + 1_000
            }
                .first()
        }
        assertEquals(400L, secondDaySales.sales.single().sale.totalCents)

        val completeHistory = withTimeout(5_000) {
            repository.observeSalesBetween(firstStart, thirdStart)
                .filter { it.size == 2 }
                .first()
        }
        assertEquals(2, completeHistory.size)
    }

    private fun createViewModel(
        fakeNow: AtomicLong,
        zone: ZoneId,
        maximumRefreshDelayMillis: Long = 60_000,
    ): StoreViewModel = ViewModelProvider(
        viewModelStore,
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                StoreViewModel(
                    repository = repository,
                    currentTimeMillis = fakeNow::get,
                    currentZoneId = { zone },
                    maximumDayRefreshDelayMillis = maximumRefreshDelayMillis,
                ) as T
        },
    )[StoreViewModel::class.java]

    private companion object {
        const val LIMA_ZONE_ID = "America/Lima"
    }
}
