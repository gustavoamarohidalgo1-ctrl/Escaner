package com.gustavo.escaner

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gustavo.escaner.data.AppDatabase
import com.gustavo.escaner.data.StoreRepository
import com.gustavo.escaner.ui.StoreViewModel
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LazyDailySummaryTest {
    @Test
    fun salesQueryStartsOnlyWhenDailySummaryIsObserved() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val queries = CopyOnWriteArrayList<String>()
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .setQueryCallback(
                { sql, _ -> queries.add(sql) },
                Executor { command -> command.run() },
            )
            .build()
        val repository = StoreRepository(database)
        repository.saveManualSale("Venta diferida", 500)
        queries.clear()

        val store = ViewModelStore()
        val viewModel = ViewModelProvider(
            store,
            StoreViewModel.factory(repository),
        )[StoreViewModel::class.java]

        try {
            // Sin observadores del resumen no debe ejecutarse ninguna consulta de ventas,
            // por mucho que el resto del arranque ya haya terminado.
            delay(300)
            assertFalse(queries.any(::isSalesSelection))

            withTimeout(5_000) {
                viewModel.dailySummary.filter { state -> state.sales.size == 1 }.first()
            }
            assertTrue(queries.any(::isSalesSelection))
        } finally {
            store.clear()
            delay(50)
            database.close()
        }
    }

    private fun isSalesSelection(query: String): Boolean =
        query.contains("FROM `sales`", ignoreCase = true) ||
            query.contains("FROM sales", ignoreCase = true)
}
