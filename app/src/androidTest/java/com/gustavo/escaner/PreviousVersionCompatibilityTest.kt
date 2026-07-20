package com.gustavo.escaner

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gustavo.escaner.data.AppDatabase
import com.gustavo.escaner.data.StoreRepository
import com.gustavo.escaner.model.Product
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PreviousVersionCompatibilityTest {
    private lateinit var context: Context
    private lateinit var databaseName: String
    private var database: AppDatabase? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        databaseName = "previous-version-${UUID.randomUUID()}.db"
    }

    @After
    fun tearDown() {
        database?.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun currentApp_opensPreviousInstalledSchema_withoutLosingRows() = runBlocking {
        createPreviousVersionDatabase()

        val currentDatabase = Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            databaseName,
        )
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3)
            .build()
            .also { database = it }
        val repository = StoreRepository(currentDatabase)

        // La migración 2→3 siembra el catálogo con la venta heredada, sin perderla.
        val rememberedProducts = repository.observeRememberedProducts().first()
        assertEquals(1, rememberedProducts.size)
        assertEquals("Producto anterior", rememberedProducts.single().displayName)
        assertEquals(275L, rememberedProducts.single().priceCents)
        assertEquals(
            Product(
                barcode = LEGACY_BARCODE,
                name = "Producto anterior",
                priceCents = 275,
            ),
            repository.findProduct(LEGACY_BARCODE),
        )
        val sales = repository.observeSalesBetween(0, 10_000).first()
        assertEquals(1, sales.size)
        assertEquals(275L, sales.single().sale.totalCents)
        assertEquals("Producto anterior", sales.single().items.single().productName)

        val queryPlan = currentDatabase.openHelper.readableDatabase
            .query(
                "EXPLAIN QUERY PLAN SELECT * FROM sales " +
                    "WHERE createdAt >= 0 AND createdAt < 10000 ORDER BY createdAt DESC",
            )
            .use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(cursor.getString(3))
                }
            }
        assertTrue(queryPlan.any { detail -> detail.contains("index_sales_createdAt") })
    }

    private fun createPreviousVersionDatabase() {
        val legacy = context.openOrCreateDatabase(databaseName, Context.MODE_PRIVATE, null)
        legacy.execSQL(
            "CREATE TABLE products (barcode TEXT NOT NULL, name TEXT NOT NULL, " +
                "priceCents INTEGER NOT NULL, PRIMARY KEY(barcode))",
        )
        legacy.execSQL(
            "CREATE TABLE sales (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "createdAt INTEGER NOT NULL, totalCents INTEGER NOT NULL)",
        )
        legacy.execSQL(
            "CREATE TABLE sale_items (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "saleId INTEGER NOT NULL, barcode TEXT NOT NULL, productName TEXT NOT NULL, " +
                "unitPriceCents INTEGER NOT NULL, quantity INTEGER NOT NULL, " +
                "FOREIGN KEY(saleId) REFERENCES sales(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        legacy.execSQL("CREATE INDEX index_sale_items_saleId ON sale_items (saleId)")
        legacy.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
        legacy.execSQL(
            "INSERT INTO room_master_table (id, identity_hash) VALUES(42, ?)",
            arrayOf<Any>(PREVIOUS_IDENTITY_HASH),
        )
        legacy.execSQL(
            "INSERT INTO products (barcode, name, priceCents) VALUES(?, ?, ?)",
            arrayOf<Any>(LEGACY_BARCODE, "Producto anterior", 275L),
        )
        legacy.execSQL(
            "INSERT INTO sales (id, createdAt, totalCents) VALUES(1, 5000, 275)",
        )
        legacy.execSQL(
            "INSERT INTO sale_items " +
                "(saleId, barcode, productName, unitPriceCents, quantity) " +
                "VALUES(1, ?, ?, 275, 1)",
            arrayOf<Any>(LEGACY_BARCODE, "Producto anterior"),
        )
        legacy.version = 1
        legacy.close()
    }

    private companion object {
        const val LEGACY_BARCODE = "7756666666666"

        // Hash extraído y verificado del APK 1.1 instalado antes de esta actualización.
        const val PREVIOUS_IDENTITY_HASH = "223c554901a409fc936c82a9b2a1b393"
    }
}
